"use client";

import { api, apiList, proxyUrl, type Query } from "./client";
import type {
  AvailabilityRule,
  Booking,
  Category,
  ConsultationEndRequestReason,
  ConsultationMessage,
  ConsultationVideo,
  ConsultationSession,
  EarningsSummary,
  EarningTransaction,
  MaterialDetail,
  Material,
  MaterialFile,
  MeResponse,
  ModerationEntry,
  Payout,
  Review,
  Service,
  TeacherDashboard,
  TeacherProfile,
} from "./types";

const id = encodeURIComponent;

export interface MaterialBody {
  title: string;
  description: string;
  category_id: string;
  language: "id" | "en";
  material_type: string;
  price: number;
  subscription_eligible: boolean;
}

export const teacherApi = {
  me: (s?: AbortSignal) => api.get<MeResponse>("me", undefined, s),
  dashboard: (s?: AbortSignal) => api.get<TeacherDashboard>("teacher/dashboard", undefined, s),

  profile: (s?: AbortSignal) => api.get<TeacherProfile>("teacher/profile", undefined, s),
  updateProfile: (b: { bio: string; expertise: string[]; languages: string[]; qualifications: string }) => api.put<TeacherProfile>("teacher/profile", b),

  categories: (s?: AbortSignal) => api.get<Category[]>("categories", { type: "MARKETPLACE" }, s),

  materials: (q: Query, s?: AbortSignal) => apiList<Material>("teacher/materials", q, s),
  /** Backend returns `{material, files}`; flattened here into MaterialDetail. */
  material: (mid: string, s?: AbortSignal) =>
    api
      .get<{ material: Material; files: MaterialFile[] } | MaterialDetail>(`teacher/materials/${id(mid)}`, undefined, s)
      .then((d): MaterialDetail => ("material" in d ? { ...d.material, files: d.files ?? [] } : d)),
  createMaterial: (b: MaterialBody) => api.post<Material>("teacher/materials", b),
  updateMaterial: (mid: string, b: Partial<MaterialBody>) => api.patch<Material>(`teacher/materials/${id(mid)}`, b),
  deleteMaterial: (mid: string) => api.del(`teacher/materials/${id(mid)}`),
  deleteFile: (mid: string, fid: string) => api.del(`teacher/materials/${id(mid)}/files/${id(fid)}`),
  fileContentUrl: (mid: string, fid: string) => `/api/proxy/teacher/materials/${id(mid)}/files/${id(fid)}/content`,
  submit: (mid: string) => api.post<Material>(`teacher/materials/${id(mid)}/submit`),
  withdraw: (mid: string) => api.post<Material>(`teacher/materials/${id(mid)}/withdraw`),
  unpublish: (mid: string) => api.post<Material>(`teacher/materials/${id(mid)}/unpublish`),
  moderation: (mid: string, s?: AbortSignal) => api.get<ModerationEntry[]>(`teacher/materials/${id(mid)}/moderation`, undefined, s),

  services: (s?: AbortSignal) => api.get<Service[]>("teacher/services", undefined, s),
  createService: (b: { title: string; description: string; duration_minutes: number; price: number; channel?: "CHAT" | "VIDEO_CALL" | "BOTH" }) =>
    api.post<Service>("teacher/services", b),
  updateService: (sid: string, b: Partial<Service>) => api.patch<Service>(`teacher/services/${id(sid)}`, b),

  availability: (s?: AbortSignal) => api.get<{ rules: AvailabilityRule[] } | AvailabilityRule[]>("teacher/availability", undefined, s),
  saveAvailability: (rules: AvailabilityRule[]) => api.put<{ rules: AvailabilityRule[] }>("teacher/availability", { rules }),

  bookings: (q: Query, s?: AbortSignal) => apiList<Booking>("teacher/bookings", q, s),
  booking: (bid: string, s?: AbortSignal) => api.get<Booking>(`teacher/bookings/${id(bid)}`, undefined, s),
  /** ADR 0019: no `meeting_url`; consultations run in the in-app chat. The client sends `{}`. */
  acceptBooking: (bid: string) => api.post<Booking>(`teacher/bookings/${id(bid)}/accept`),
  rejectBooking: (bid: string, reason: string) => api.post<Booking>(`teacher/bookings/${id(bid)}/reject`, { reason }),
  cancelBooking: (bid: string, reason: string) => api.post<Booking>(`teacher/bookings/${id(bid)}/cancel`, { reason }),
  rescheduleBooking: (bid: string, start_at: string) => api.post<Booking>(`teacher/bookings/${id(bid)}/reschedule`, { start_at }),
  completeBooking: (bid: string, teacher_notes?: string) => api.post<Booking>(`teacher/bookings/${id(bid)}/complete`, teacher_notes ? { teacher_notes } : {}),
  noShowBooking: (bid: string) => api.post<Booking>(`teacher/bookings/${id(bid)}/no-show`),
  patchBooking: (bid: string, b: { teacher_notes: string }) => api.patch<Booking>(`teacher/bookings/${id(bid)}`, b),

  // In-app consultation sessions (TT-031, ADR 0019). Session ids are only kept in memory.
  /** 201 = new session, 200 = the booking's existing ACTIVE session (join). */
  startSession: (bid: string) => api.post<ConsultationSession>(`teacher/bookings/${id(bid)}/sessions`),
  /** Sessions of a booking, newest first. */
  bookingSessions: (bid: string, s?: AbortSignal) =>
    api.get<ConsultationSession[] | null>(`teacher/bookings/${id(bid)}/sessions`, undefined, s).then((d) => d ?? []),
  session: (sid: string, s?: AbortSignal) => api.get<ConsultationSession>(`consultation-sessions/${id(sid)}`, undefined, s),
  heartbeat: (sid: string) => api.post<ConsultationSession>(`consultation-sessions/${id(sid)}/heartbeat`),
  endSession: (sid: string, reason: ConsultationEndRequestReason) => api.post<ConsultationSession>(`consultation-sessions/${id(sid)}/end`, { reason }),
  messages: (sid: string, afterSeq: number, s?: AbortSignal, limit = 200) =>
    api
      .get<ConsultationMessage[] | null>(`consultation-sessions/${id(sid)}/messages`, { after_seq: afterSeq, limit }, s)
      .then((d) => d ?? []),
  sendMessage: (sid: string, body: string) => api.post<ConsultationMessage>(`consultation-sessions/${id(sid)}/messages`, { body }),
  /** TT-048: LiveKit token for an ACTIVE Video Call session (never stored). */
  video: (sid: string) => api.post<ConsultationVideo>(`consultation-sessions/${id(sid)}/video`),

  earningsSummary: (q: Query, s?: AbortSignal) => api.get<EarningsSummary>("teacher/earnings/summary", q, s),
  earningsTransactions: (q: Query, s?: AbortSignal) => apiList<EarningTransaction>("teacher/earnings/transactions", q, s),
  payouts: (q: Query, s?: AbortSignal) => apiList<Payout>("teacher/payouts", q, s),
  reviews: (q: Query, s?: AbortSignal) => apiList<Review>("teacher/reviews", q, s),
};

/** GET /teacher/availability shape is not pinned in the contract; accept both. */
export function normalizeRules(r: { rules: AvailabilityRule[] } | AvailabilityRule[] | null | undefined): AvailabilityRule[] {
  if (!r) return [];
  return Array.isArray(r) ? r : (r.rules ?? []);
}

/**
 * Ends a session while the page is going away (`pagehide`, `visibilitychange` → hidden, unmount).
 * `fetch` with `keepalive: true` lets the request outlive the page. It is a same-origin POST to the
 * BFF proxy, so the browser sends `Origin` (and `Sec-Fetch-Site: same-origin`) and the proxy's
 * same-origin check (`isSameOrigin`) passes unchanged; the auth cookies travel with it
 * (`credentials: "same-origin"`). Best effort: errors are ignored, because the server also ends the
 * session after 30 s without a heartbeat.
 */
export function endSessionOnLeave(sid: string): void {
  try {
    void fetch(proxyUrl(`consultation-sessions/${id(sid)}/end`), {
      method: "POST",
      keepalive: true,
      credentials: "same-origin",
      cache: "no-store",
      headers: { "Content-Type": "application/json", Accept: "application/json" },
      body: JSON.stringify({ reason: "LEFT_APP" satisfies ConsultationEndRequestReason }),
    }).catch(() => undefined);
  } catch {
    // fetch can throw synchronously while the document is unloading; the heartbeat timeout covers it.
  }
}
