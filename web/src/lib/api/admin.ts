"use client";

import { api, apiList, type Query } from "./client";
import type {
  AdminDashboard,
  AdminMaterialDetail,
  AdminOrderDetail,
  AdminTeacher,
  AdminTeacherDetail,
  AdminUserDetail,
  AuditLog,
  Booking,
  Category,
  Integrations,
  LearningContent,
  Material,
  Order,
  Payout,
  Plan,
  PlatformSettings,
  Refund,
  RevenuePoint,
  Service,
  SimulationLabel,
  SimulationLabelInput,
  SimulationStats,
  Subscription,
  User,
  UserReport,
} from "./types";

const id = encodeURIComponent;

export const adminApi = {
  dashboard: (s?: AbortSignal) => api.get<AdminDashboard>("admin/dashboard", undefined, s),

  users: (q: Query, s?: AbortSignal) => apiList<User>("admin/users", q, s),
  user: (uid: string, s?: AbortSignal) => api.get<AdminUserDetail>(`admin/users/${id(uid)}`, undefined, s),
  suspendUser: (uid: string, reason: string) => api.post(`admin/users/${id(uid)}/suspend`, { reason }),
  activateUser: (uid: string) => api.post(`admin/users/${id(uid)}/activate`),

  teachers: (q: Query, s?: AbortSignal) => apiList<AdminTeacher>("admin/teachers", q, s),
  teacher: (tid: string, s?: AbortSignal) => api.get<AdminTeacherDetail>(`admin/teachers/${id(tid)}`, undefined, s),
  teacherDocumentUrl: (tid: string) => `/api/proxy/admin/teachers/${id(tid)}/verification-document`,
  approveTeacher: (tid: string) => api.post(`admin/teachers/${id(tid)}/approve`),
  rejectTeacher: (tid: string, reason: string) => api.post(`admin/teachers/${id(tid)}/reject`, { reason }),

  materials: (q: Query, s?: AbortSignal) => apiList<Material>("admin/materials", q, s),
  material: (mid: string, s?: AbortSignal) => api.get<AdminMaterialDetail>(`admin/materials/${id(mid)}`, undefined, s),
  materialFileUrl: (mid: string, fid: string) => `/api/proxy/admin/materials/${id(mid)}/files/${id(fid)}/content`,
  approveMaterial: (mid: string) => api.post(`admin/materials/${id(mid)}/approve`),
  rejectMaterial: (mid: string, reason: string) => api.post(`admin/materials/${id(mid)}/reject`, { reason }),
  unpublishMaterial: (mid: string, reason: string) => api.post(`admin/materials/${id(mid)}/unpublish`, { reason }),
  republishMaterial: (mid: string) => api.post(`admin/materials/${id(mid)}/republish`),
  featureMaterial: (mid: string, featured: boolean) => api.patch(`admin/materials/${id(mid)}/featured`, { featured }),

  /** Returns a plain array (no pagination). */
  categories: (q: Query, s?: AbortSignal) => api.get<Category[] | null>("admin/categories", q, s).then((d) => d ?? []),
  createCategory: (b: Omit<Category, "id">) => api.post<Category>("admin/categories", b),
  updateCategory: (cid: string, b: Partial<Category>) => api.patch<Category>(`admin/categories/${id(cid)}`, b),
  deleteCategory: (cid: string) => api.del(`admin/categories/${id(cid)}`),

  /** `?category=NUMBER|LETTER|VOCABULARY|OBJECT`; returns a plain array (no pagination). */
  contents: (q: Query, s?: AbortSignal) => api.get<LearningContent[] | null>("admin/learning/contents", q, s).then((d) => d ?? []),
  createContent: (b: Omit<LearningContent, "id">) => api.post<LearningContent>("admin/learning/contents", b),
  updateContent: (cid: string, b: Partial<LearningContent>) => api.patch<LearningContent>(`admin/learning/contents/${id(cid)}`, b),
  deleteContent: (cid: string) => api.del(`admin/learning/contents/${id(cid)}`),

  plans: (s?: AbortSignal) => apiList<Plan>("admin/subscription-plans", undefined, s),
  createPlan: (b: Omit<Plan, "id">) => api.post<Plan>("admin/subscription-plans", b),
  updatePlan: (pid: string, b: Partial<Plan>) => api.patch<Plan>(`admin/subscription-plans/${id(pid)}`, b),
  subscriptions: (q: Query, s?: AbortSignal) => apiList<Subscription & { parent?: { id: string; name: string } }>("admin/subscriptions", q, s),

  orders: (q: Query, s?: AbortSignal) => apiList<Order & { parent?: { id: string; name: string } }>("admin/orders", q, s),
  order: (oid: string, s?: AbortSignal) => api.get<AdminOrderDetail>(`admin/orders/${id(oid)}`, undefined, s),
  reconcileOrder: (oid: string) => api.post<Order>(`admin/orders/${id(oid)}/reconcile`),
  refunds: (q: Query, s?: AbortSignal) => apiList<Refund>("admin/refunds", q, s),
  approveRefund: (rid: string) => api.post(`admin/refunds/${id(rid)}/approve`),
  rejectRefund: (rid: string, reason: string) => api.post(`admin/refunds/${id(rid)}/reject`, { reason }),
  payouts: (q: Query, s?: AbortSignal) => apiList<Payout>("admin/payouts", q, s),
  createPayout: (teacher_id: string) => api.post<Payout>("admin/payouts", { teacher_id }),
  markPayoutProcessed: (pid: string) => api.post(`admin/payouts/${id(pid)}/mark-processed`),
  rejectPayout: (pid: string, reason: string) => api.post(`admin/payouts/${id(pid)}/reject`, { reason }),

  bookings: (q: Query, s?: AbortSignal) => apiList<Booking>("admin/bookings", q, s),
  cancelBooking: (bid: string, reason: string) => api.post(`admin/bookings/${id(bid)}/cancel`, { reason }),
  services: (q: Query, s?: AbortSignal) => apiList<Service & { teacher?: { id: string; name: string } }>("admin/services", q, s),
  suspendService: (sid: string) => api.post(`admin/services/${id(sid)}/suspend`),
  activateService: (sid: string) => api.post(`admin/services/${id(sid)}/activate`),

  reports: (q: Query, s?: AbortSignal) => apiList<UserReport>("admin/reports", q, s),
  resolveReport: (rid: string, b: { status: "RESOLVED" | "DISMISSED"; resolution: string }) => api.post(`admin/reports/${id(rid)}/resolve`, b),

  settings: (s?: AbortSignal) => api.get<PlatformSettings>("admin/settings", undefined, s),
  saveSettings: (b: PlatformSettings) => api.put<PlatformSettings>("admin/settings", b),
  integrations: (s?: AbortSignal) => api.get<Integrations>("admin/integrations", undefined, s),
  simulationLabels: (q: Query, s?: AbortSignal) => apiList<SimulationLabel>("admin/simulation/labels", q, s),
  createSimulationLabel: (b: SimulationLabelInput) => api.post<SimulationLabel>("admin/simulation/labels", b),
  updateSimulationLabel: (lid: string, b: Partial<SimulationLabelInput>) => api.patch<SimulationLabel>(`admin/simulation/labels/${id(lid)}`, b),
  deleteSimulationLabel: (lid: string) => api.del(`admin/simulation/labels/${id(lid)}`),
  simulationStats: (s?: AbortSignal) => api.get<SimulationStats>("admin/simulation/stats", undefined, s),

  revenue: (q: Query, s?: AbortSignal) => api.get<RevenuePoint[]>("admin/analytics/revenue", q, s),
  auditLogs: (q: Query, s?: AbortSignal) => apiList<AuditLog>("admin/audit-logs", q, s),
  broadcast: (b: { audience: "PARENT" | "TEACHER" | "ALL"; title: string; body: string }) => api.post<{ recipients: number }>("admin/notifications/broadcast", b),
};
