// Types mirror docs/api/api.md (TemanTumbuh REST API Contract v1).
// Do not add fields the contract does not define; request them from temantumbuh-backend.

export type Role = "PARENT" | "TEACHER" | "ADMIN";
export type UserStatus = "ACTIVE" | "SUSPENDED";
export type VerificationStatus = "PENDING" | "VERIFIED" | "REJECTED";
export type CategoryType = "MARKETPLACE" | "LEARNING";
export type LearningCategoryCode = "NUMBER" | "LETTER" | "VOCABULARY" | "OBJECT";
export type MaterialStatus = "DRAFT" | "PENDING" | "APPROVED" | "REJECTED" | "UNPUBLISHED";
export type MaterialType = "PDF" | "VIDEO" | "AUDIO" | "IMAGE" | "WORKSHEET";
export type Language = "id" | "en";
export type FileKind = "MAIN" | "PREVIEW" | "COVER";
export type OrderType = "MATERIAL" | "SUBSCRIPTION" | "CONSULTATION";
export type PaymentStatus = "PENDING" | "PAID" | "FAILED" | "EXPIRED" | "CANCELLED" | "REFUNDED";
export type SubscriptionStatus = "ACTIVE" | "EXPIRED" | "CANCELLED";
export type BookingStatus =
  | "PENDING_PAYMENT"
  | "WAITING_CONFIRMATION"
  | "CONFIRMED"
  | "REJECTED"
  | "CANCELLED"
  | "COMPLETED"
  | "NO_SHOW"
  | "EXPIRED";
export type RefundStatus = "REQUESTED" | "APPROVED" | "REJECTED" | "COMPLETED";
export type CommissionStatus = "PENDING" | "EARNED" | "PAID_OUT" | "VOID";
export type PayoutStatus = "PENDING" | "PROCESSED_SIMULATED" | "REJECTED";
export type ReportTarget = "MATERIAL" | "BOOKING" | "USER" | "SIMULATION";
export type ReportStatus = "OPEN" | "RESOLVED" | "DISMISSED";
export type NotificationCategory =
  | "PAYMENT"
  | "CONSULTATION"
  | "MATERIAL"
  | "ACCOUNT"
  | "EARNINGS"
  | "ADMIN"
  | "ANNOUNCEMENT";
export type SimulationKind = "GESTURE" | "OBJECT";

export interface ListMeta {
  page: number;
  page_size: number;
  total: number;
}

export interface Paginated<T> {
  data: T[];
  meta: ListMeta;
}

export interface ApiErrorBody {
  error: { code: string; message: string; details?: Record<string, string> };
}

export interface User {
  id: string;
  name: string;
  email: string;
  phone: string | null;
  role: Role;
  status: UserStatus;
  language: Language;
  created_at: string;
}

export interface Tokens {
  access_token: string;
  refresh_token: string;
  token_type: "Bearer";
  expires_in: number;
}

export interface TeacherProfile {
  user_id: string;
  name: string;
  bio: string | null;
  expertise: string[];
  languages: string[];
  qualifications: string | null;
  photo_url: string | null;
  verification_status: VerificationStatus;
  verified_at: string | null;
  rejection_reason: string | null;
  rating_avg: number | null;
  rating_count: number;
}

export interface MeResponse {
  user: User;
  teacher_profile?: TeacherProfile | null;
}

export interface Category {
  id: string;
  type: CategoryType;
  code: string | null;
  name: string;
  slug: string;
  sort_order: number;
  is_active: boolean;
}

export interface LearningContent {
  id: string;
  category_code: LearningCategoryCode;
  key: string;
  display: string;
  quantity: number | null;
  emoji: string | null;
  image_url: string | null;
  word_id: string | null;
  word_en: string | null;
  sentence_id: string | null;
  sentence_en: string | null;
  audio_text_id: string | null;
  audio_text_en: string | null;
  sort_order: number;
  is_active: boolean;
}

export interface Material {
  id: string;
  teacher: { id: string; name: string; photo_url: string | null };
  category: Category;
  title: string;
  description: string;
  language: Language;
  material_type: MaterialType;
  price: number;
  subscription_eligible: boolean;
  status: MaterialStatus;
  featured: boolean;
  cover_url: string | null;
  has_preview: boolean;
  rejection_reason: string | null;
  sales_count: number;
  created_at: string;
  updated_at: string;
}

export interface MaterialFile {
  id: string;
  kind: FileKind;
  original_name: string;
  mime_type: string;
  size_bytes: number;
  created_at: string;
}

export interface ModerationEntry {
  action: string;
  from_status: MaterialStatus | null;
  to_status: MaterialStatus;
  reason: string | null;
  actor_name: string;
  actor_role?: Role | null;
  created_at: string;
}

/** GET /teacher/materials/{id} — material plus files. */
export interface MaterialDetail extends Material {
  files?: MaterialFile[];
  moderation_history?: ModerationEntry[];
}

/** GET /admin/materials/{id} — wrapped material, files and moderation history. */
export interface AdminMaterialDetail {
  material: Material;
  files: Pick<MaterialFile, "id" | "kind" | "original_name" | "mime_type" | "size_bytes">[];
  moderation: ModerationEntry[];
}

export interface Plan {
  id: string;
  name: string;
  description: string;
  price: number;
  duration_days: number;
  benefits: string[];
  is_active: boolean;
  /** What the plan opens (ADR 0024). */
  access: PlanAccess;
}

export type PlanAccess = "MATERIALS" | "AI" | "ALL";

export interface Payment {
  provider: "MIDTRANS";
  status: PaymentStatus;
  snap_token?: string | null;
  redirect_url?: string | null;
  payment_type: string | null;
  client_key?: string | null;
  is_production: boolean;
}

export interface OrderItem {
  item_type: OrderType;
  title: string;
  unit_price: number;
  quantity: number;
  material_id: string | null;
  plan_id: string | null;
  booking_id: string | null;
}

export interface Order {
  id: string;
  order_code: string;
  type: OrderType;
  status: PaymentStatus;
  total_amount: number;
  currency: "IDR";
  items: OrderItem[];
  payment: Payment;
  expires_at: string | null;
  paid_at: string | null;
  created_at: string;
  updated_at: string;
}

export interface Subscription {
  id: string;
  plan: Plan;
  status: SubscriptionStatus;
  starts_at: string;
  ends_at: string;
  order_id: string;
  created_at: string;
}

export type ConsultationChannel = "CHAT" | "VIDEO_CALL" | "BOTH";

export interface Service {
  id: string;
  teacher_id: string;
  title: string;
  description: string;
  duration_minutes: number;
  price: number;
  channel?: ConsultationChannel;
  is_active: boolean;
  is_suspended: boolean;
  /** Present on admin listings. */
  teacher_name?: string;
}

export interface Review {
  id: string;
  booking_id: string;
  rating: number;
  comment: string | null;
  parent_name: string;
  created_at: string;
}

export interface Booking {
  id: string;
  service: Service;
  teacher: { id: string; name: string; photo_url: string | null };
  parent: { id: string; name: string };
  start_at: string;
  end_at: string;
  status: BookingStatus;
  topic_note: string | null;
  teacher_notes: string | null;
  cancel_reason: string | null;
  hold_expires_at: string | null;
  order_id: string | null;
  review: Review | null;
  created_at: string;
}

/**
 * In-app consultation chat (ADR 0019, TT-031). Consultations happen only inside TemanTumbuh;
 * `meeting_url` is no longer part of the booking contract.
 */
export type ConsultationSessionStatus = "ACTIVE" | "ENDED";
export type ConsultationEndReason = "LEFT_APP" | "ENDED_BY_PARENT" | "ENDED_BY_TEACHER" | "HEARTBEAT_TIMEOUT" | "BOOKING_ENDED";
/** Reason a client sends to `POST /consultation-sessions/{id}/end`. */
export type ConsultationEndRequestReason = "LEFT_APP" | "USER_ENDED";

/** `POST /consultation-sessions/{id}/video` (TT-048, ADR 0025): a short-lived LiveKit token, kept only in memory. */
export interface ConsultationVideo {
  url: string;
  room: string;
  token: string;
  expires_at: string;
}

export interface ConsultationSession {
  id: string;
  booking_id: string;
  status: ConsultationSessionStatus;
  started_by: "PARENT" | "TEACHER";
  started_at: string;
  ended_at: string | null;
  end_reason: ConsultationEndReason | null;
  parent_joined_at: string | null;
  teacher_joined_at: string | null;
  /** The booking `end_at`. */
  closes_at: string;
}

export interface ConsultationMessage {
  id: string;
  session_id: string;
  /** Monotonic cursor for `after_seq` polling. */
  seq: number;
  sender_role: "PARENT" | "TEACHER";
  body: string;
  created_at: string;
}

export interface Notification {
  id: string;
  type: string;
  category: NotificationCategory;
  title: string;
  body: string;
  deep_link: string | null;
  data: Record<string, unknown>;
  read_at: string | null;
  created_at: string;
}

export interface NotificationPreference {
  category: NotificationCategory;
  push_enabled: boolean;
  email_enabled: boolean;
}

// Teacher
export interface TeacherDashboard {
  published_materials: number;
  pending_materials: number;
  sales_count: number;
  gross_sales: number;
  net_earnings: number;
  upcoming_bookings: number;
  recent_activity: { type: string; title: string; created_at: string }[];
}

export interface AvailabilityRule {
  weekday: number; // 0 = Sunday
  specific_date?: string | null; // YYYY-MM-DD (Asia/Jakarta); null/undefined = weekly recurring
  start_time: string; // HH:MM
  end_time: string; // HH:MM
  channel?: ConsultationChannel; // CHAT | VIDEO_CALL | BOTH
}

export interface EarningsSummary {
  gross: number;
  commission: number;
  net: number;
  available: number;
  pending: number;
  paid_out: number;
}

export interface EarningTransaction {
  id: string;
  order_code: string;
  source_type: string;
  title: string;
  gross_amount: number;
  commission_amount: number;
  net_amount: number;
  status: CommissionStatus;
  created_at: string;
}

export interface Payout {
  id: string;
  amount: number;
  status: PayoutStatus;
  note: string | null;
  created_at: string;
  processed_at: string | null;
  /** Present on admin listings. */
  teacher_id?: string;
  teacher_name?: string;
  simulated?: boolean;
  /** Legacy shape, kept for compatibility. */
  teacher?: { id: string; name: string } | null;
}

export interface Refund {
  id: string;
  order_id: string;
  order_code?: string;
  amount: number;
  status: RefundStatus;
  reason: string | null;
  review_note?: string | null;
  reviewed_at?: string | null;
  completed_at?: string | null;
  created_at: string;
}

export interface PaymentEvent {
  source: string;
  transaction_status: string | null;
  fraud_status: string | null;
  status_code: string | null;
  resulting_status: PaymentStatus | null;
  applied: boolean;
  created_at: string;
}

export interface AdminOrderDetail {
  order: Order;
  payment_events: PaymentEvent[];
  refunds: Refund[];
}

// Admin
export interface AdminDashboard {
  parents: number;
  teachers: number;
  pending_verifications: number;
  pending_materials: number;
  orders_by_status: Record<string, number>;
  active_subscriptions: number;
  bookings_by_status: Record<string, number>;
  revenue_total: number;
  commission_total: number;
  recent_audit: AuditLog[];
}

export interface AuditLog {
  id: string;
  actor_id: string | null;
  actor_name?: string | null;
  action: string;
  target_type?: string | null;
  target_id?: string | null;
  details?: Record<string, unknown> | null;
  created_at: string;
}

export interface AdminUserDetail {
  user: User;
  teacher_profile?: TeacherProfile | null;
  counts?: Record<string, number>;
  /** Reason given at the last suspend; null if never suspended or after activate. */
  suspended_reason?: string | null;
}

export interface AdminTeacher extends TeacherProfile {
  email?: string;
}

export interface VerificationHistoryEntry {
  status: VerificationStatus;
  note?: string | null;
  reason?: string | null;
  created_at: string;
  [key: string]: unknown;
}

export interface AdminTeacherDetail {
  profile: AdminTeacher;
  verification_history: VerificationHistoryEntry[];
  document_url?: string | null;
}

export interface UserReport {
  id: string;
  target_type: ReportTarget;
  target_id: string;
  reason: string;
  status: ReportStatus;
  resolution: string | null;
  reporter_name?: string | null;
  created_at: string;
}

export interface PlatformSettings {
  commission_rate_bps: number;
  booking_hold_minutes: number;
  gesture_simulation_enabled: boolean;
  object_simulation_enabled: boolean;
}

export interface Integrations {
  midtrans: { configured: boolean; is_production: boolean };
  fcm: { configured: boolean };
  email?: { configured: boolean };
  redis: string;
  mongo: string;
}

export interface SimulationLabel {
  id: string;
  kind: SimulationKind;
  label: string;
  is_active: boolean;
  /** List responses embed the linked content instead of the id. */
  content?: LearningContent | null;
  learning_content_id?: string;
}

export interface SimulationLabelInput {
  kind: SimulationKind;
  label: string;
  learning_content_id: string;
  is_active: boolean;
}

export interface SimulationStats {
  mode?: "SIMULATED";
  gesture: Record<string, number>;
  object: Record<string, number>;
  total: number;
}

export interface RevenuePoint {
  date: string;
  gross: number;
  commission: number;
  orders: number;
}
