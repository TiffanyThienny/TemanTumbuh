"use client";

import { ApiError, errorMessage } from "@/lib/api/errors";
import { endSessionOnLeave, teacherApi } from "@/lib/api/teacher";
import type { ConsultationEndReason, ConsultationMessage, ConsultationSession } from "@/lib/api/types";
import { formatDateTime } from "@/lib/format";

/**
 * In-app consultation chat engine for the Teacher web (TT-031, ADR 0019).
 *
 * Rules this file enforces on the client (the backend enforces them too):
 * - A session starts or is joined only through an explicit `start()` call (a user click).
 * - The session id lives only in this object's memory: never in storage or the URL, so a reload,
 *   focus or visibility change can never resume it.
 * - While ACTIVE: messages are polled every 2.5 s (`after_seq` cursor) and a heartbeat is sent every 10 s.
 * - `leave()` (page hidden, `pagehide`, unmount) ends the session with `LEFT_APP` through a keepalive
 *   request and stops all timers. After any end, polling stops and only a new explicit `start()` continues.
 */

export const POLL_MS = 2500;
export const HEARTBEAT_MS = 10_000;
/** A session may start from 10 minutes before `start_at` until `end_at` (UX hint only; the server decides). */
export const SESSION_OPENS_BEFORE_MS = 10 * 60_000;
const PAGE_LIMIT = 200;

export type SessionPhase = "idle" | "starting" | "active" | "ended";

export interface SessionSnapshot {
  phase: SessionPhase;
  session: ConsultationSession | null;
  messages: ConsultationMessage[];
  /** Blocking error of the last user action (start, send, end). */
  error: string | null;
  /** A background request (poll or heartbeat) failed; the chat keeps retrying. */
  connectionIssue: boolean;
  sending: boolean;
  ending: boolean;
}

export const INITIAL_SNAPSHOT: SessionSnapshot = {
  phase: "idle",
  session: null,
  messages: [],
  error: null,
  connectionIssue: false,
  sending: false,
  ending: false,
};

export interface SessionDeps {
  startSession: (bookingId: string) => Promise<ConsultationSession>;
  session: (sessionId: string) => Promise<ConsultationSession>;
  heartbeat: (sessionId: string) => Promise<ConsultationSession>;
  endSession: (sessionId: string, reason: "USER_ENDED") => Promise<ConsultationSession>;
  messages: (sessionId: string, afterSeq: number) => Promise<ConsultationMessage[]>;
  sendMessage: (sessionId: string, body: string) => Promise<ConsultationMessage>;
  endOnLeave: (sessionId: string) => void;
}

export const defaultSessionDeps: SessionDeps = {
  startSession: (b) => teacherApi.startSession(b),
  session: (s) => teacherApi.session(s),
  heartbeat: (s) => teacherApi.heartbeat(s),
  endSession: (s, r) => teacherApi.endSession(s, r),
  messages: (s, after) => teacherApi.messages(s, after, undefined, PAGE_LIMIT),
  sendMessage: (s, body) => teacherApi.sendMessage(s, body),
  endOnLeave: endSessionOnLeave,
};

export const END_REASON_TEXT: Record<ConsultationEndReason, string> = {
  LEFT_APP: "Salah satu peserta meninggalkan halaman atau aplikasi.",
  ENDED_BY_PARENT: "Orang tua mengakhiri sesi.",
  ENDED_BY_TEACHER: "Kamu mengakhiri sesi.",
  HEARTBEAT_TIMEOUT: "Koneksi salah satu peserta terputus lebih dari 30 detik.",
  BOOKING_ENDED: "Waktu konsultasi sudah berakhir.",
};

export function endReasonText(reason: ConsultationEndReason | null | undefined): string {
  return (reason && END_REASON_TEXT[reason]) || "Sesi sudah ditutup.";
}

const SESSION_ERROR_TEXT: Record<string, string> = {
  BOOKING_NOT_CONFIRMED: "Sesi hanya bisa dimulai untuk konsultasi yang sudah dikonfirmasi.",
  SESSION_WINDOW_CLOSED: "Sesi hanya bisa dimulai 10 menit sebelum jadwal hingga jadwal konsultasi berakhir.",
  SESSION_ENDED: "Sesi sudah berakhir.",
  NOT_FOUND: "Konsultasi atau sesi tidak ditemukan.",
};

export function sessionErrorMessage(err: unknown): string {
  if (err instanceof ApiError && SESSION_ERROR_TEXT[err.code]) return SESSION_ERROR_TEXT[err.code];
  return errorMessage(err);
}

/** Client-side hint for the start button. `reason` explains why it is disabled. */
export function sessionWindow(startAt: string, endAt: string, now: number): { open: boolean; reason?: string } {
  const opens = new Date(startAt).getTime() - SESSION_OPENS_BEFORE_MS;
  const closes = new Date(endAt).getTime();
  if (now < opens) return { open: false, reason: `Sesi bisa dimulai mulai ${formatDateTime(new Date(opens))}.` };
  if (now > closes) return { open: false, reason: "Waktu konsultasi sudah berakhir." };
  return { open: true };
}

/** Merges new messages into the list: unique by id, ascending `seq`. */
export function mergeMessages(current: ConsultationMessage[], incoming: ConsultationMessage[]): ConsultationMessage[] {
  if (incoming.length === 0) return current;
  const byId = new Map(current.map((m) => [m.id, m]));
  for (const m of incoming) byId.set(m.id, m);
  return [...byId.values()].sort((a, b) => a.seq - b.seq);
}

/** Loads every message after `afterSeq`, page by page (read-only transcripts use this too). */
export async function loadAllMessages(
  fetchPage: (afterSeq: number) => Promise<ConsultationMessage[]>,
  afterSeq = 0,
  maxPages = 50,
): Promise<ConsultationMessage[]> {
  let all: ConsultationMessage[] = [];
  let cursor = afterSeq;
  for (let i = 0; i < maxPages; i++) {
    const page = await fetchPage(cursor);
    all = mergeMessages(all, page);
    if (page.length < PAGE_LIMIT) break;
    cursor = page.reduce((max, m) => Math.max(max, m.seq), cursor);
  }
  return all;
}

const isSessionEnded = (e: unknown) => e instanceof ApiError && e.code === "SESSION_ENDED";

export class ConsultationSessionController {
  private snap: SessionSnapshot = INITIAL_SNAPSHOT;
  private readonly listeners = new Set<() => void>();
  /** In memory only. Cleared on every end. */
  private sessionId: string | null = null;
  private lastSeq = 0;
  private pollTimer: ReturnType<typeof setInterval> | null = null;
  private heartbeatTimer: ReturnType<typeof setInterval> | null = null;
  private polling = false;
  /** Set when the page is left while a start request is still in flight. */
  private leftWhileStarting = false;

  constructor(
    private readonly bookingId: string,
    private readonly deps: SessionDeps = defaultSessionDeps,
    private readonly timing: { pollMs: number; heartbeatMs: number } = { pollMs: POLL_MS, heartbeatMs: HEARTBEAT_MS },
  ) {}

  subscribe = (listener: () => void) => {
    this.listeners.add(listener);
    return () => {
      this.listeners.delete(listener);
    };
  };

  getSnapshot = () => this.snap;

  private set(patch: Partial<SessionSnapshot>) {
    this.snap = { ...this.snap, ...patch };
    for (const l of this.listeners) l();
  }

  /** Explicit start or join (201 new, 200 existing ACTIVE session). */
  start = async (): Promise<void> => {
    if (this.snap.phase === "starting" || this.snap.phase === "active") return;
    const previous = this.snap.phase;
    this.leftWhileStarting = false;
    this.set({ phase: "starting", error: null, connectionIssue: false });
    let s: ConsultationSession;
    try {
      s = await this.deps.startSession(this.bookingId);
    } catch (e) {
      this.set({ phase: previous, error: sessionErrorMessage(e) });
      return;
    }
    if (this.leftWhileStarting) {
      this.leftWhileStarting = false;
      if (s.status === "ACTIVE") this.deps.endOnLeave(s.id);
      this.set({ phase: "ended", session: { ...s, ...localEnd(s) }, messages: [] });
      return;
    }
    this.sessionId = s.id;
    this.lastSeq = 0;
    this.set({ session: s, messages: [], phase: s.status === "ACTIVE" ? "active" : "ended" });
    await this.pull(s.id);
    if (s.status === "ACTIVE" && this.sessionId === s.id) {
      this.pollTimer = setInterval(() => void this.pull(s.id), this.timing.pollMs);
      this.heartbeatTimer = setInterval(() => void this.beat(s.id), this.timing.heartbeatMs);
    } else {
      this.sessionId = null;
    }
  };

  /** Fetches messages after the cursor. Also used once after an end to show the final transcript. */
  private async pull(sid: string, force = false): Promise<void> {
    if (this.polling && !force) return;
    this.polling = true;
    try {
      const incoming = await loadAllMessages((after) => this.deps.messages(sid, after), this.lastSeq, 5);
      if (this.snap.session?.id !== sid) return;
      if (incoming.length) {
        this.lastSeq = incoming.reduce((max, m) => Math.max(max, m.seq), this.lastSeq);
        this.set({ messages: mergeMessages(this.snap.messages, incoming), connectionIssue: false });
      } else if (this.snap.connectionIssue) {
        this.set({ connectionIssue: false });
      }
    } catch {
      if (this.sessionId === sid) this.set({ connectionIssue: true });
    } finally {
      this.polling = false;
    }
  }

  private async beat(sid: string): Promise<void> {
    try {
      const s = await this.deps.heartbeat(sid);
      if (this.sessionId !== sid) return;
      if (s.status === "ENDED") await this.finish(s);
      else this.set({ session: s, connectionIssue: false });
    } catch (e) {
      if (this.sessionId !== sid) return;
      if (isSessionEnded(e)) await this.finishFromServer(sid);
      else this.set({ connectionIssue: true });
    }
  }

  private stopTimers() {
    if (this.pollTimer) clearInterval(this.pollTimer);
    if (this.heartbeatTimer) clearInterval(this.heartbeatTimer);
    this.pollTimer = null;
    this.heartbeatTimer = null;
  }

  /** Server reported SESSION_ENDED: stop at once, then read the reason (sessions stay readable). */
  private async finishFromServer(sid: string) {
    this.stopTimers();
    this.sessionId = null;
    const fallback = this.snap.session ? { ...this.snap.session, status: "ENDED" as const } : null;
    this.set({ phase: "ended" });
    let s: ConsultationSession | null = fallback;
    try {
      s = await this.deps.session(sid);
    } catch {
      // keep the fallback; the reason shows as "Sesi sudah ditutup."
    }
    if (s) await this.finish(s);
  }

  private async finish(s: ConsultationSession) {
    this.stopTimers();
    this.sessionId = null;
    this.set({ phase: "ended", session: s, connectionIssue: false });
    await this.pull(s.id, true);
  }

  send = async (body: string): Promise<boolean> => {
    const sid = this.sessionId;
    if (!sid || this.snap.sending) return false;
    this.set({ sending: true, error: null });
    try {
      const m = await this.deps.sendMessage(sid, body);
      if (this.snap.session?.id === sid) {
        this.lastSeq = Math.max(this.lastSeq, m.seq);
        this.set({ messages: mergeMessages(this.snap.messages, [m]) });
      }
      return true;
    } catch (e) {
      if (isSessionEnded(e) && this.sessionId === sid) {
        this.set({ error: SESSION_ERROR_TEXT.SESSION_ENDED });
        await this.finishFromServer(sid);
      } else {
        this.set({ error: sessionErrorMessage(e) });
      }
      return false;
    } finally {
      this.set({ sending: false });
    }
  };

  /** "Akhiri sesi": `USER_ENDED`. Timers stop even if the request fails (the server then times out). */
  end = async (): Promise<void> => {
    const sid = this.sessionId;
    if (!sid) return;
    this.stopTimers();
    this.sessionId = null;
    this.set({ ending: true, error: null });
    try {
      const s = await this.deps.endSession(sid, "USER_ENDED");
      await this.finish(s);
    } catch (e) {
      const current = this.snap.session;
      this.set({
        phase: "ended",
        session: current ? { ...current, ...localEnd(current, "ENDED_BY_TEACHER") } : null,
        error: `Sesi dihentikan di perangkat ini, tetapi server belum mengonfirmasi (${sessionErrorMessage(e)}). Server menutup sesi otomatis setelah 30 detik tanpa sinyal.`,
      });
    } finally {
      this.set({ ending: false });
    }
  };

  /**
   * Page hidden, `pagehide` or unmount: end with `LEFT_APP` (keepalive) and never reconnect.
   * Safe to call repeatedly; does nothing without an active or starting session.
   */
  leave = (): void => {
    if (this.snap.phase === "starting") {
      this.leftWhileStarting = true;
      return;
    }
    const sid = this.sessionId;
    if (!sid) return;
    this.stopTimers();
    this.sessionId = null;
    this.deps.endOnLeave(sid);
    const current = this.snap.session;
    this.set({ phase: "ended", session: current ? { ...current, ...localEnd(current) } : null, connectionIssue: false });
  };
}

function localEnd(s: ConsultationSession, reason: ConsultationEndReason = "LEFT_APP"): Partial<ConsultationSession> {
  return { status: "ENDED", end_reason: s.end_reason ?? reason, ended_at: s.ended_at ?? new Date().toISOString() };
}
