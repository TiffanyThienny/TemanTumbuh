import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "@/lib/api/errors";
import { endSessionOnLeave } from "@/lib/api/teacher";
import type { ConsultationMessage, ConsultationSession } from "@/lib/api/types";
import {
  ConsultationSessionController,
  HEARTBEAT_MS,
  POLL_MS,
  mergeMessages,
  sessionErrorMessage,
  sessionWindow,
  type SessionDeps,
} from "./consultation-session";

const MIN = 60_000;

function session(over: Partial<ConsultationSession> = {}): ConsultationSession {
  return {
    id: "s1",
    booking_id: "b1",
    status: "ACTIVE",
    started_by: "TEACHER",
    started_at: "2026-12-01T10:00:00Z",
    ended_at: null,
    end_reason: null,
    parent_joined_at: null,
    teacher_joined_at: "2026-12-01T10:00:00Z",
    closes_at: "2026-12-01T11:00:00Z",
    ...over,
  };
}

const msg = (seq: number, sender_role: "PARENT" | "TEACHER" = "PARENT"): ConsultationMessage => ({
  id: `m${seq}`,
  session_id: "s1",
  seq,
  sender_role,
  body: `pesan ${seq}`,
  created_at: "2026-12-01T10:00:00Z",
});

function makeDeps(over: Partial<SessionDeps> = {}) {
  const deps = {
    startSession: vi.fn(async () => session()),
    session: vi.fn(async () => session()),
    heartbeat: vi.fn(async () => session()),
    endSession: vi.fn(async () => session({ status: "ENDED", end_reason: "ENDED_BY_TEACHER", ended_at: "2026-12-01T10:05:00Z" })),
    messages: vi.fn(async (): Promise<ConsultationMessage[]> => []),
    sendMessage: vi.fn(async (_sid: string, body: string) => ({ ...msg(9, "TEACHER"), body })),
    endOnLeave: vi.fn(),
  };
  // Overrides are vi.fn mocks too; keep the mock-typed shape for assertions.
  return Object.assign(deps, over) as typeof deps;
}

beforeEach(() => vi.useFakeTimers());
afterEach(() => {
  vi.useRealTimers();
  vi.unstubAllGlobals();
});

describe("sessionWindow", () => {
  const start = "2026-12-01T10:00:00Z";
  const end = "2026-12-01T11:00:00Z";
  const t = (iso: string) => new Date(iso).getTime();
  it("opens 10 minutes before start_at and closes at end_at", () => {
    expect(sessionWindow(start, end, t(start) - 10 * MIN - 1).open).toBe(false);
    expect(sessionWindow(start, end, t(start) - 10 * MIN - 1).reason).toMatch(/^Sesi bisa dimulai mulai/);
    expect(sessionWindow(start, end, t(start) - 10 * MIN).open).toBe(true);
    expect(sessionWindow(start, end, t(end)).open).toBe(true);
    expect(sessionWindow(start, end, t(end) + 1)).toEqual({ open: false, reason: "Waktu konsultasi sudah berakhir." });
  });
});

describe("helpers", () => {
  it("merges messages unique by id in ascending seq", () => {
    expect(mergeMessages([msg(3), msg(1)], [msg(2), msg(3)]).map((m) => m.seq)).toEqual([1, 2, 3]);
  });
  it("maps the session error codes to clear messages", () => {
    expect(sessionErrorMessage(new ApiError(409, "BOOKING_NOT_CONFIRMED", "x"))).toMatch(/sudah dikonfirmasi/);
    expect(sessionErrorMessage(new ApiError(409, "SESSION_WINDOW_CLOSED", "x"))).toMatch(/10 menit sebelum jadwal/);
    expect(sessionErrorMessage(new ApiError(500, "INTERNAL", "Server error"))).toBe("Server error");
  });
});

describe("ConsultationSessionController", () => {
  it("does nothing until start(); then polls with the after_seq cursor and sends heartbeats", async () => {
    const deps = makeDeps();
    deps.messages.mockResolvedValueOnce([msg(1), msg(2)]).mockResolvedValueOnce([msg(3)]);
    const c = new ConsultationSessionController("b1", deps);
    await vi.advanceTimersByTimeAsync(30_000);
    expect(deps.startSession).not.toHaveBeenCalled();
    expect(deps.messages).not.toHaveBeenCalled();

    await c.start();
    expect(deps.startSession).toHaveBeenCalledWith("b1");
    expect(c.getSnapshot().phase).toBe("active");
    expect(deps.messages).toHaveBeenLastCalledWith("s1", 0);
    expect(c.getSnapshot().messages.map((m) => m.seq)).toEqual([1, 2]);

    await vi.advanceTimersByTimeAsync(POLL_MS);
    expect(deps.messages).toHaveBeenLastCalledWith("s1", 2);
    expect(c.getSnapshot().messages.map((m) => m.seq)).toEqual([1, 2, 3]);
    await vi.advanceTimersByTimeAsync(POLL_MS);
    expect(deps.messages).toHaveBeenLastCalledWith("s1", 3);

    expect(deps.heartbeat).not.toHaveBeenCalled();
    deps.heartbeat.mockResolvedValueOnce(session({ parent_joined_at: "2026-12-01T10:01:00Z" }));
    await vi.advanceTimersByTimeAsync(HEARTBEAT_MS - 2 * POLL_MS);
    expect(deps.heartbeat).toHaveBeenCalledTimes(1);
    expect(c.getSnapshot().session?.parent_joined_at).toBe("2026-12-01T10:01:00Z");
    c.leave();
  });

  it("stops polling after a heartbeat 409 SESSION_ENDED and shows the server's end reason", async () => {
    const deps = makeDeps({
      heartbeat: vi.fn(async () => {
        throw new ApiError(409, "SESSION_ENDED", "ended");
      }),
      session: vi.fn(async () => session({ status: "ENDED", end_reason: "ENDED_BY_PARENT", ended_at: "2026-12-01T10:09:00Z" })),
    });
    const c = new ConsultationSessionController("b1", deps);
    await c.start();
    await vi.advanceTimersByTimeAsync(HEARTBEAT_MS);
    const snap = c.getSnapshot();
    expect(snap.phase).toBe("ended");
    expect(snap.session?.end_reason).toBe("ENDED_BY_PARENT");
    const polls = deps.messages.mock.calls.length;
    const beats = deps.heartbeat.mock.calls.length;
    await vi.advanceTimersByTimeAsync(60_000);
    expect(deps.messages).toHaveBeenCalledTimes(polls);
    expect(deps.heartbeat).toHaveBeenCalledTimes(beats);
    expect(deps.startSession).toHaveBeenCalledTimes(1);
  });

  it("ends when a heartbeat returns an ENDED session (e.g. BOOKING_ENDED)", async () => {
    const deps = makeDeps({ heartbeat: vi.fn(async () => session({ status: "ENDED", end_reason: "BOOKING_ENDED" })) });
    const c = new ConsultationSessionController("b1", deps);
    await c.start();
    await vi.advanceTimersByTimeAsync(HEARTBEAT_MS);
    expect(c.getSnapshot().phase).toBe("ended");
    expect(c.getSnapshot().session?.end_reason).toBe("BOOKING_ENDED");
  });

  it("leave() ends with LEFT_APP once, stops timers and never reconnects", async () => {
    const deps = makeDeps();
    const c = new ConsultationSessionController("b1", deps);
    await c.start();
    c.leave();
    c.leave();
    expect(deps.endOnLeave).toHaveBeenCalledTimes(1);
    expect(deps.endOnLeave).toHaveBeenCalledWith("s1");
    expect(c.getSnapshot().phase).toBe("ended");
    expect(c.getSnapshot().session?.end_reason).toBe("LEFT_APP");
    const polls = deps.messages.mock.calls.length;
    await vi.advanceTimersByTimeAsync(60_000);
    expect(deps.messages).toHaveBeenCalledTimes(polls);
    expect(deps.heartbeat).not.toHaveBeenCalled();
    expect(deps.startSession).toHaveBeenCalledTimes(1);
  });

  it("leaving while the start request is in flight ends the new session right away", async () => {
    let resolve!: (s: ConsultationSession) => void;
    const deps = makeDeps({ startSession: vi.fn(() => new Promise<ConsultationSession>((r) => (resolve = r))) });
    const c = new ConsultationSessionController("b1", deps);
    const p = c.start();
    c.leave();
    resolve(session());
    await p;
    expect(deps.endOnLeave).toHaveBeenCalledWith("s1");
    expect(c.getSnapshot().phase).toBe("ended");
    await vi.advanceTimersByTimeAsync(30_000);
    expect(deps.messages).not.toHaveBeenCalled();
    expect(deps.heartbeat).not.toHaveBeenCalled();
  });

  it("end() sends USER_ENDED, and a new session needs an explicit start()", async () => {
    const deps = makeDeps();
    const c = new ConsultationSessionController("b1", deps);
    await c.start();
    await c.end();
    expect(deps.endSession).toHaveBeenCalledWith("s1", "USER_ENDED");
    expect(c.getSnapshot().phase).toBe("ended");
    expect(c.getSnapshot().session?.end_reason).toBe("ENDED_BY_TEACHER");
    await vi.advanceTimersByTimeAsync(30_000);
    expect(deps.startSession).toHaveBeenCalledTimes(1);

    deps.startSession.mockResolvedValueOnce(session({ id: "s2" }));
    await c.start();
    expect(c.getSnapshot().phase).toBe("active");
    expect(c.getSnapshot().session?.id).toBe("s2");
    expect(c.getSnapshot().messages).toEqual([]);
    c.leave();
    expect(deps.endOnLeave).toHaveBeenCalledWith("s2");
  });

  it("send() appends the message; a 409 SESSION_ENDED ends the session", async () => {
    const deps = makeDeps();
    const c = new ConsultationSessionController("b1", deps);
    await c.start();
    expect(await c.send("Halo")).toBe(true);
    expect(deps.sendMessage).toHaveBeenCalledWith("s1", "Halo");
    expect(c.getSnapshot().messages.map((m) => m.body)).toEqual(["Halo"]);

    deps.sendMessage.mockRejectedValueOnce(new ApiError(409, "SESSION_ENDED", "ended"));
    deps.session.mockResolvedValueOnce(session({ status: "ENDED", end_reason: "HEARTBEAT_TIMEOUT" }));
    expect(await c.send("Masih di sana?")).toBe(false);
    expect(c.getSnapshot().phase).toBe("ended");
    expect(c.getSnapshot().session?.end_reason).toBe("HEARTBEAT_TIMEOUT");
  });

  it("start errors keep the chat idle with a clear message", async () => {
    const deps = makeDeps({
      startSession: vi.fn(async () => {
        throw new ApiError(409, "SESSION_WINDOW_CLOSED", "closed");
      }),
    });
    const c = new ConsultationSessionController("b1", deps);
    await c.start();
    expect(c.getSnapshot().phase).toBe("idle");
    expect(c.getSnapshot().error).toMatch(/10 menit sebelum jadwal/);
  });
});

describe("endSessionOnLeave", () => {
  it("sends a same-origin keepalive POST through the BFF proxy", () => {
    const fetchMock = vi.fn(async () => new Response(null, { status: 200 }));
    vi.stubGlobal("fetch", fetchMock);
    endSessionOnLeave("s 1");
    const [url, init] = fetchMock.mock.calls[0] as unknown as [string, RequestInit];
    expect(url).toBe("/api/proxy/consultation-sessions/s%201/end");
    expect(init).toMatchObject({ method: "POST", keepalive: true, credentials: "same-origin", cache: "no-store" });
    expect(JSON.parse(String(init.body))).toEqual({ reason: "LEFT_APP" });
  });
});
