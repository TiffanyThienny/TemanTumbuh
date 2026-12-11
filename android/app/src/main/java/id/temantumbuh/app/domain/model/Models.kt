package id.temantumbuh.app.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/*
 * Wire + domain models matching docs/api/api.md (Core objects). Field names use snake_case on the wire.
 * Money is integer IDR (Long). Times are RFC 3339 UTC strings, formatted in the UI layer.
 * Child learning profiles (ADR 0007, ADR 0018) belong to one Parent account; a child is never an account.
 */

@Serializable
data class Envelope<T>(val data: T, val meta: PageMeta? = null)

/**
 * For endpoints whose `data` may be JSON null (e.g. `GET /me/subscription` with no active subscription).
 * Needed because Retrofit resolves the serializer from the erased Java type, so `Envelope<X?>` loses the
 * nullability and `{"data":null}` would fail to decode.
 */
@Serializable
data class OptionalEnvelope<T : Any>(val data: T? = null, val meta: PageMeta? = null)

@Serializable
data class PageMeta(val page: Int = 1, @SerialName("page_size") val pageSize: Int = 20, val total: Int = 0)

@Serializable
data class ApiErrorBody(val error: ApiErrorDetail? = null)

/** `details` is a field->message object for VALIDATION_ERROR; kept as [JsonElement] so other shapes never break parsing. */
@Serializable
data class ApiErrorDetail(val code: String = "", val message: String = "", val details: JsonElement? = null)

@Serializable
data class User(
    val id: String,
    val name: String,
    val email: String,
    val phone: String? = null,
    val role: String,
    val status: String = "ACTIVE",
    val language: String = "id",
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class Tokens(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("token_type") val tokenType: String = "Bearer",
    @SerialName("expires_in") val expiresIn: Long = 900,
)

@Serializable
data class AuthPayload(val user: User, val tokens: Tokens)

/**
 * `POST /auth/register/parent` (TT-034): 201 `{user, verification_required: true}` without tokens when the email must
 * be verified first. [tokens] is only present on an older backend that signed the new account in at once.
 */
@Serializable
data class RegisterPayload(
    val user: User,
    @SerialName("verification_required") val verificationRequired: Boolean = false,
    /** False when the server could not send the code: a resend is allowed at once. */
    @SerialName("email_sent") val emailSent: Boolean = true,
    val tokens: Tokens? = null,
)

/** `POST /auth/verify-email/resend` → 202 `{accepted: true, resend_after_seconds: 60}` (always, no enumeration). */
@Serializable
data class ResendPayload(
    val accepted: Boolean = true,
    @SerialName("resend_after_seconds") val resendAfterSeconds: Int? = null,
)

@Serializable
data class TokensPayload(val tokens: Tokens)

@Serializable
data class MePayload(val user: User)

@Serializable
data class Category(
    val id: String,
    val type: String,
    val code: String? = null,
    val name: String,
    val slug: String = "",
    @SerialName("sort_order") val sortOrder: Int = 0,
    @SerialName("is_active") val isActive: Boolean = true,
)

@Serializable
data class LearningContent(
    val id: String,
    @SerialName("category_code") val categoryCode: String,
    val key: String = "",
    val display: String = "",
    val quantity: Int? = null,
    val emoji: String? = null,
    @SerialName("image_url") val imageUrl: String? = null,
    @SerialName("word_id") val wordId: String? = null,
    @SerialName("word_en") val wordEn: String? = null,
    @SerialName("sentence_id") val sentenceId: String? = null,
    @SerialName("sentence_en") val sentenceEn: String? = null,
    @SerialName("audio_text_id") val audioTextId: String? = null,
    @SerialName("audio_text_en") val audioTextEn: String? = null,
    @SerialName("sort_order") val sortOrder: Int = 0,
    @SerialName("is_active") val isActive: Boolean = true,
)

@Serializable
data class TeacherSummary(val id: String, val name: String, @SerialName("photo_url") val photoUrl: String? = null)

@Serializable
data class MaterialAccess(
    val owned: Boolean = false,
    @SerialName("via_subscription") val viaSubscription: Boolean = false,
    @SerialName("can_download") val canDownload: Boolean = false,
)

@Serializable
data class Material(
    val id: String,
    val teacher: TeacherSummary? = null,
    val category: Category? = null,
    val title: String,
    val description: String = "",
    val language: String = "id",
    @SerialName("material_type") val materialType: String = "PDF",
    val price: Long = 0,
    @SerialName("subscription_eligible") val subscriptionEligible: Boolean = false,
    val status: String = "APPROVED",
    val featured: Boolean = false,
    @SerialName("cover_url") val coverUrl: String? = null,
    @SerialName("has_preview") val hasPreview: Boolean = false,
    @SerialName("sales_count") val salesCount: Int = 0,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    val access: MaterialAccess? = null,
)

@Serializable
data class Plan(
    val id: String,
    val name: String,
    val description: String = "",
    val price: Long,
    @SerialName("duration_days") val durationDays: Int,
    val benefits: List<String> = emptyList(),
    @SerialName("is_active") val isActive: Boolean = true,
    /** What the plan opens (ADR 0024): [PlanAccess.MATERIALS], [PlanAccess.AI] or [PlanAccess.ALL]. */
    val access: String = PlanAccess.MATERIALS,
) {
    val opensMaterials: Boolean get() = access == PlanAccess.MATERIALS || access == PlanAccess.ALL
    val opensAi: Boolean get() = access == PlanAccess.AI || access == PlanAccess.ALL
}

object PlanAccess {
    const val MATERIALS = "MATERIALS"
    const val AI = "AI"
    const val ALL = "ALL"
}

/** `GET /me/access` (ADR 0024): what the Parent can open now, computed by the server. */
@Serializable
data class AccessInfo(
    val materials: Boolean = false,
    val ai: Boolean = false,
    /** SUBSCRIPTION, TRIAL or null. */
    @SerialName("ai_source") val aiSource: String? = null,
    @SerialName("ai_trial_ends_at") val aiTrialEndsAt: String? = null,
    @SerialName("ai_trial_available") val aiTrialAvailable: Boolean = false,
    val subscriptions: List<Subscription> = emptyList(),
)

@Serializable
data class OrderItem(
    @SerialName("item_type") val itemType: String,
    val title: String,
    @SerialName("unit_price") val unitPrice: Long,
    val quantity: Int = 1,
    @SerialName("material_id") val materialId: String? = null,
    @SerialName("plan_id") val planId: String? = null,
    @SerialName("booking_id") val bookingId: String? = null,
)

@Serializable
data class Payment(
    val provider: String = "MIDTRANS",
    val status: String,
    @SerialName("snap_token") val snapToken: String? = null,
    @SerialName("redirect_url") val redirectUrl: String? = null,
    @SerialName("payment_type") val paymentType: String? = null,
    @SerialName("client_key") val clientKey: String? = null,
    @SerialName("is_production") val isProduction: Boolean = false,
)

@Serializable
data class Order(
    val id: String,
    @SerialName("order_code") val orderCode: String,
    val type: String,
    val status: String,
    @SerialName("total_amount") val totalAmount: Long,
    val currency: String = "IDR",
    val items: List<OrderItem> = emptyList(),
    val payment: Payment? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
    @SerialName("paid_at") val paidAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
)

@Serializable
data class Subscription(
    val id: String,
    val plan: Plan,
    val status: String,
    @SerialName("starts_at") val startsAt: String,
    @SerialName("ends_at") val endsAt: String,
    @SerialName("order_id") val orderId: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class LibraryItem(
    val material: Material,
    val source: String,
    @SerialName("granted_at") val grantedAt: String? = null,
)

/** RefundDTO (backend finance.go); returned by `POST /orders/{id}/refund-request`. */
@Serializable
data class Refund(
    val id: String,
    val status: String,
    val reason: String? = null,
    @SerialName("order_id") val orderId: String? = null,
    @SerialName("order_code") val orderCode: String? = null,
    val amount: Long = 0,
    @SerialName("review_note") val reviewNote: String? = null,
    @SerialName("reviewed_at") val reviewedAt: String? = null,
    @SerialName("completed_at") val completedAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class TeacherProfile(
    @SerialName("user_id") val userId: String,
    val name: String,
    val bio: String? = null,
    val expertise: List<String> = emptyList(),
    val languages: List<String> = emptyList(),
    val qualifications: String? = null,
    @SerialName("photo_url") val photoUrl: String? = null,
    @SerialName("verification_status") val verificationStatus: String? = null,
    @SerialName("verified_at") val verifiedAt: String? = null,
    @SerialName("rating_avg") val ratingAvg: Double = 0.0,
    @SerialName("rating_count") val ratingCount: Int = 0,
)

@Serializable
data class Service(
    val id: String,
    @SerialName("teacher_id") val teacherId: String = "",
    val title: String,
    val description: String = "",
    @SerialName("duration_minutes") val durationMinutes: Int,
    val price: Long,
    val channel: String = "CHAT",
    @SerialName("is_active") val isActive: Boolean = true,
    @SerialName("is_suspended") val isSuspended: Boolean = false,
)

@Serializable
data class TeacherDetail(
    val profile: TeacherProfile,
    val services: List<Service> = emptyList(),
    @SerialName("rating_avg") val ratingAvg: Double = 0.0,
    @SerialName("rating_count") val ratingCount: Int = 0,
)

@Serializable
data class Slot(@SerialName("start_at") val startAt: String, @SerialName("end_at") val endAt: String)

@Serializable
data class PartyRef(val id: String, val name: String, @SerialName("photo_url") val photoUrl: String? = null)

@Serializable
data class Review(
    val id: String,
    @SerialName("booking_id") val bookingId: String? = null,
    val rating: Int,
    val comment: String? = null,
    @SerialName("parent_name") val parentName: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class Booking(
    val id: String,
    val service: Service? = null,
    val teacher: PartyRef? = null,
    val parent: PartyRef? = null,
    @SerialName("start_at") val startAt: String,
    @SerialName("end_at") val endAt: String,
    /** Booking price snapshot (IDR). */
    val price: Long = 0,
    val status: String,
    /** Server sends "" when no note was given. */
    @SerialName("topic_note") val topicNote: String? = null,
    // No meeting_url since TT-031 (ADR 0019): consultations happen only inside the app. An old key is ignored.
    @SerialName("teacher_notes") val teacherNotes: String? = null,
    @SerialName("cancel_reason") val cancelReason: String? = null,
    @SerialName("hold_expires_at") val holdExpiresAt: String? = null,
    @SerialName("order_id") val orderId: String? = null,
    /** Status of the linked order (PENDING/PAID/...), null when no order exists yet. */
    @SerialName("payment_status") val paymentStatus: String? = null,
    val review: Review? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

/**
 * In-app consultation chat session (TT-031, ADR 0019). [status] is `ACTIVE` or `ENDED`; an ended session never
 * becomes active again. [closesAt] is the booking `end_at`. The id is kept in memory only, never persisted.
 */
@Serializable
data class ConsultationSession(
    val id: String,
    @SerialName("booking_id") val bookingId: String,
    val status: String,
    @SerialName("started_by") val startedBy: String = "",
    @SerialName("started_at") val startedAt: String,
    @SerialName("ended_at") val endedAt: String? = null,
    /** `LEFT_APP`, `ENDED_BY_PARENT`, `ENDED_BY_TEACHER`, `HEARTBEAT_TIMEOUT` or `BOOKING_ENDED`; null while active. */
    @SerialName("end_reason") val endReason: String? = null,
    @SerialName("parent_joined_at") val parentJoinedAt: String? = null,
    @SerialName("teacher_joined_at") val teacherJoinedAt: String? = null,
    @SerialName("closes_at") val closesAt: String? = null,
) {
    val isActive: Boolean get() = status == "ACTIVE"
}

/**
 * `POST /consultation-sessions/{id}/video` (TT-048, ADR 0025): a short-lived LiveKit token for the session's
 * room. Kept only in memory while the call runs; never stored, logged or shown.
 */
@Serializable
data class ConsultationVideo(
    val url: String,
    val room: String,
    val token: String,
    @SerialName("expires_at") val expiresAt: String? = null,
) {
    override fun toString(): String = "ConsultationVideo(room=$room)" // never print the token
}

/** One chat message; [seq] is the polling cursor (monotonic for the whole database, gaps are normal). */
@Serializable
data class ConsultationMessage(
    val id: String,
    @SerialName("session_id") val sessionId: String,
    val seq: Long,
    @SerialName("sender_role") val senderRole: String,
    val body: String,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class Notification(
    val id: String,
    val type: String = "",
    val category: String = "",
    val title: String,
    val body: String = "",
    @SerialName("deep_link") val deepLink: String? = null,
    @SerialName("read_at") val readAt: String? = null,
    @SerialName("created_at") val createdAt: String,
)

@Serializable
data class UnreadCount(val count: Int)

@Serializable
data class ReadAllResult(val updated: Int = 0)

@Serializable
data class NotificationPreference(
    val category: String,
    @SerialName("push_enabled") val pushEnabled: Boolean,
    @SerialName("email_enabled") val emailEnabled: Boolean,
)

/** Response of GET/PUT `notifications/preferences`. Email delivery is not available in this phase. */
@Serializable
data class NotificationPreferences(
    val items: List<NotificationPreference> = emptyList(),
    @SerialName("email_available") val emailAvailable: Boolean = false,
)

/** Body of PUT `notifications/preferences`: only `items` is accepted. */
@Serializable
data class UpdatePreferencesRequest(val items: List<NotificationPreference>)

@Serializable
data class LearningSession(
    val id: String,
    @SerialName("category_codes") val categoryCodes: List<String> = emptyList(),
    @SerialName("activities_attempted") val activitiesAttempted: Int = 0,
    @SerialName("activities_completed") val activitiesCompleted: Int = 0,
    @SerialName("simulated_events") val simulatedEvents: Int = 0,
    @SerialName("started_at") val startedAt: String,
    @SerialName("ended_at") val endedAt: String? = null,
    @SerialName("duration_seconds") val durationSeconds: Long? = null,
    /** Child learning profile the session belongs to (ADR 0018); null for sessions without a child. */
    @SerialName("child_id") val childId: String? = null,
)

/**
 * Child learning profile from `GET /me/children` (ADR 0007, ADR 0018): nickname, birth year and learning needs
 * only. [estimatedAge] and [ageNotice] are computed by the server on every read; [locked] is kept for compatibility,
 * always false since TT-033 (ADR 0018 amended) and ignored by the app.
 */
@Serializable
data class ChildProfileDto(
    val id: String,
    val nickname: String,
    @SerialName("birth_year") val birthYear: Int,
    @SerialName("learning_needs") val learningNeeds: List<String> = emptyList(),
    @SerialName("estimated_age") val estimatedAge: Int = 0,
    @SerialName("age_notice") val ageNotice: Boolean = false,
    val locked: Boolean = false,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
)

@Serializable
data class SimulationLabel(
    val label: String,
    val id: String? = null,
    val kind: String? = null,
    @SerialName("is_active") val isActive: Boolean = true,
    /** Null when the label has no linked learning content. */
    val content: LearningContent? = null,
)

@Serializable
data class SimulationConfig(
    val mode: String = "SIMULATED",
    @SerialName("gesture_enabled") val gestureEnabled: Boolean = false,
    @SerialName("object_enabled") val objectEnabled: Boolean = false,
    @SerialName("gesture_labels") val gestureLabels: List<SimulationLabel> = emptyList(),
    @SerialName("object_labels") val objectLabels: List<SimulationLabel> = emptyList(),
    val disclaimer: String = SIMULATION_DISCLAIMER,
)

@Serializable
data class SimulationResult(
    val mode: String,
    val kind: String,
    val label: String,
    @SerialName("finger_count") val fingerCount: Int? = null,
    val content: LearningContent? = null,
    val disclaimer: String = SIMULATION_DISCLAIMER,
    /** False when the event could not be stored (e.g. MongoDB unavailable); the result is still valid. */
    @SerialName("event_recorded") val eventRecorded: Boolean = false,
)

/** Exact disclaimer from the API contract; used as fallback when the server omits it. */
const val SIMULATION_DISCLAIMER = "Hasil ini adalah simulasi, bukan prediksi AI sungguhan."


// ---- Request bodies ----
@Serializable data class LoginRequest(val email: String, val password: String)
@Serializable data class RegisterParentRequest(
    val name: String,
    val email: String,
    val password: String,
    val phone: String? = null,
    /** App language "id"/"en" picked on Register (TT-034); null = not sent. */
    val language: String? = null,
)
/** TT-034 (review M-1): the account password is required; a wrong one is a 422 `INVALID_CODE` like a wrong code. */
@Serializable data class VerifyEmailRequest(val email: String, val code: String, val password: String)
@Serializable data class ResendVerificationRequest(val email: String)
@Serializable data class RefreshRequest(@SerialName("refresh_token") val refreshToken: String)
@Serializable data class LogoutRequest(@SerialName("refresh_token") val refreshToken: String, @SerialName("device_token") val deviceToken: String? = null)
@Serializable data class UpdateMeRequest(val name: String? = null, val phone: String? = null, val language: String? = null)
@Serializable data class ChangePasswordRequest(@SerialName("current_password") val currentPassword: String, @SerialName("new_password") val newPassword: String)
@Serializable data class SimulationRequest(@SerialName("selected_label") val selectedLabel: String, @SerialName("session_id") val sessionId: String? = null)
@Serializable data class StartSessionRequest(
    @SerialName("category_code") val categoryCode: String,
    /** Optional (ADR 0018); omitted from the JSON when null (AppJson explicitNulls = false). */
    @SerialName("child_id") val childId: String? = null,
)
@Serializable data class ChildProfileRequest(
    val nickname: String,
    @SerialName("birth_year") val birthYear: Int,
    @SerialName("learning_needs") val learningNeeds: List<String> = emptyList(),
)
@Serializable data class SessionEventRequest(val type: String, @SerialName("content_id") val contentId: String? = null, @SerialName("category_code") val categoryCode: String? = null)
@Serializable data class CreateOrderRequest(
    val type: String,
    @SerialName("material_id") val materialId: String? = null,
    @SerialName("plan_id") val planId: String? = null,
    @SerialName("booking_id") val bookingId: String? = null,
)
@Serializable data class ReasonRequest(val reason: String)
@Serializable data class CreateBookingRequest(@SerialName("service_id") val serviceId: String, @SerialName("start_at") val startAt: String, @SerialName("topic_note") val topicNote: String? = null)
@Serializable data class RescheduleRequest(@SerialName("start_at") val startAt: String)
@Serializable data class ReviewRequest(val rating: Int, val comment: String? = null)
/** `POST /consultation-sessions/{id}/end`: [reason] is `LEFT_APP` or `USER_ENDED`. */
@Serializable data class EndSessionRequest(val reason: String)
/** `POST /consultation-sessions/{id}/messages`: trimmed, 1–2000 characters. */
@Serializable data class SendMessageRequest(val body: String)
@Serializable data class DeviceRequest(val token: String, val platform: String = "ANDROID")
