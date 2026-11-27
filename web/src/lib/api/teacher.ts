"use client";

import { api, apiList, type Query } from "./client";
import type {
  AvailabilityRule,
  Booking,
  Category,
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
  createService: (b: { title: string; description: string; duration_minutes: number; price: number }) => api.post<Service>("teacher/services", b),
  updateService: (sid: string, b: Partial<Service>) => api.patch<Service>(`teacher/services/${id(sid)}`, b),

  availability: (s?: AbortSignal) => api.get<{ rules: AvailabilityRule[] } | AvailabilityRule[]>("teacher/availability", undefined, s),
  saveAvailability: (rules: AvailabilityRule[]) => api.put<{ rules: AvailabilityRule[] }>("teacher/availability", { rules }),

  bookings: (q: Query, s?: AbortSignal) => apiList<Booking>("teacher/bookings", q, s),
  booking: (bid: string, s?: AbortSignal) => api.get<Booking>(`teacher/bookings/${id(bid)}`, undefined, s),
  acceptBooking: (bid: string, meeting_url: string) => api.post<Booking>(`teacher/bookings/${id(bid)}/accept`, { meeting_url }),
  rejectBooking: (bid: string, reason: string) => api.post<Booking>(`teacher/bookings/${id(bid)}/reject`, { reason }),
  cancelBooking: (bid: string, reason: string) => api.post<Booking>(`teacher/bookings/${id(bid)}/cancel`, { reason }),
  rescheduleBooking: (bid: string, start_at: string) => api.post<Booking>(`teacher/bookings/${id(bid)}/reschedule`, { start_at }),
  completeBooking: (bid: string, teacher_notes?: string) => api.post<Booking>(`teacher/bookings/${id(bid)}/complete`, teacher_notes ? { teacher_notes } : {}),
  noShowBooking: (bid: string) => api.post<Booking>(`teacher/bookings/${id(bid)}/no-show`),
  patchBooking: (bid: string, b: { meeting_url?: string; teacher_notes?: string }) => api.patch<Booking>(`teacher/bookings/${id(bid)}`, b),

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
