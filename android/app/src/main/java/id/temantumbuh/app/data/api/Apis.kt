package id.temantumbuh.app.data.api

import id.temantumbuh.app.domain.model.*
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/*
 * Retrofit interfaces, one per contract section of docs/api/api.md. Paths are relative to {API_BASE_URL}/api/v1/.
 * Split by area so tests can fake a small interface.
 */

interface AuthApi {
    /** 201 `{user, verification_required: true}` without tokens (TT-034); 503 `EMAIL_NOT_CONFIGURED`. */
    @POST("auth/register/parent")
    suspend fun registerParent(@Body body: RegisterParentRequest): Envelope<RegisterPayload>

    /** 200 `{user, tokens}`; 422 `INVALID_CODE` (`details.attempts_left`), 410 `CODE_EXPIRED`. */
    @POST("auth/verify-email")
    suspend fun verifyEmail(@Body body: VerifyEmailRequest): Envelope<AuthPayload>

    /** Always 202 `{accepted, resend_after_seconds}` (no account enumeration); 503 `EMAIL_NOT_CONFIGURED`. */
    @POST("auth/verify-email/resend")
    suspend fun resendVerification(@Body body: ResendVerificationRequest): Envelope<ResendPayload>

    @POST("auth/login")
    suspend fun login(@Body body: LoginRequest): Envelope<AuthPayload>

    @POST("auth/logout")
    suspend fun logout(@Body body: LogoutRequest): Response<Unit>
}

interface AccountApi {
    @GET("me")
    suspend fun me(): Envelope<MePayload>

    @PATCH("me")
    suspend fun updateMe(@Body body: UpdateMeRequest): Envelope<MePayload>

    @POST("me/password")
    suspend fun changePassword(@Body body: ChangePasswordRequest): Response<Unit>
}

/** Child learning profiles (ADR 0007, ADR 0018 amended in TT-033). Adding any profile needs an active subscription. */
interface ChildApi {
    @GET("me/children")
    suspend fun list(): Envelope<List<ChildProfileDto>>

    /** 201; 402 `CHILD_LIMIT_REACHED` (no ACTIVE subscription, limit 0), 422 `CHILD_AGE_OUT_OF_RANGE` / `VALIDATION_ERROR`. */
    @POST("me/children")
    suspend fun create(@Body body: ChildProfileRequest): Envelope<ChildProfileDto>

    /** 200; profiles stay editable after the subscription ends (ADR 0018 amended). */
    @PATCH("me/children/{id}")
    suspend fun update(@Path("id") id: String, @Body body: ChildProfileRequest): Envelope<ChildProfileDto>

    /** 204. */
    @DELETE("me/children/{id}")
    suspend fun delete(@Path("id") id: String): Response<Unit>
}

interface LearningApi {
    @GET("learning/categories")
    suspend fun categories(): Envelope<List<Category>>

    @GET("learning/contents")
    suspend fun contents(@Query("category") category: String): Envelope<List<LearningContent>>

    @POST("learning/sessions")
    suspend fun startSession(@Body body: StartSessionRequest): Envelope<LearningSession>

    @POST("learning/sessions/{id}/events")
    suspend fun sendEvent(@Path("id") id: String, @Body body: SessionEventRequest): Response<Unit>

    @POST("learning/sessions/{id}/complete")
    suspend fun completeSession(@Path("id") id: String): Envelope<LearningSession>

    @GET("learning/sessions")
    suspend fun sessions(@Query("page") page: Int = 1, @Query("page_size") pageSize: Int = 20): Envelope<List<LearningSession>>

    @GET("learning/sessions/{id}")
    suspend fun session(@Path("id") id: String): Envelope<LearningSession>
}

interface SimulationApi {
    @GET("simulation/config")
    suspend fun config(): Envelope<SimulationConfig>

    @POST("simulation/gesture")
    suspend fun gesture(@Body body: SimulationRequest): Envelope<SimulationResult>

    @POST("simulation/object")
    suspend fun detectObject(@Body body: SimulationRequest): Envelope<SimulationResult>
}

interface CatalogApi {
    @GET("categories")
    suspend fun categories(@Query("type") type: String = "MARKETPLACE"): Envelope<List<Category>>

    @GET("materials")
    suspend fun materials(
        @Query("q") q: String? = null,
        @Query("category_id") categoryId: String? = null,
        @Query("sort") sort: String? = null,
        @Query("featured") featured: Boolean? = null,
        @Query("page") page: Int = 1,
        @Query("page_size") pageSize: Int = 20,
        // Documented filters (docs/api/api.md, GET /materials). null = not sent.
        @Query("teacher_id") teacherId: String? = null,
        @Query("subscription_eligible") subscriptionEligible: Boolean? = null,
        @Query("min_price") minPrice: Long? = null,
        @Query("max_price") maxPrice: Long? = null,
    ): Envelope<List<Material>>

    @GET("materials/{id}")
    suspend fun material(@Path("id") id: String): Envelope<Material>

    @GET("teachers")
    suspend fun teachers(
        @Query("q") q: String? = null,
        @Query("expertise") expertise: String? = null,
        @Query("page") page: Int = 1,
        @Query("page_size") pageSize: Int = 20,
    ): Envelope<List<TeacherProfile>>

    @GET("teachers/{id}")
    suspend fun teacher(@Path("id") id: String): Envelope<TeacherDetail>

    @GET("teachers/{id}/reviews")
    suspend fun teacherReviews(@Path("id") id: String, @Query("page") page: Int = 1): Envelope<List<Review>>

    @GET("teachers/{id}/slots")
    suspend fun slots(
        @Path("id") teacherId: String,
        @Query("service_id") serviceId: String,
        @Query("from") from: String,
        @Query("days") days: Int = 7,
    ): Envelope<List<Slot>>

    @GET("subscription-plans")
    suspend fun plans(): Envelope<List<Plan>>
}

interface CommerceApi {
    @POST("orders")
    suspend fun createOrder(@Body body: CreateOrderRequest): Envelope<Order>

    @GET("orders/{id}")
    suspend fun order(@Path("id") id: String): Envelope<Order>

    @POST("orders/{id}/refresh-status")
    suspend fun refreshStatus(@Path("id") id: String): Envelope<Order>

    @POST("orders/{id}/cancel")
    suspend fun cancelOrder(@Path("id") id: String): Envelope<Order>

    @POST("orders/{id}/refund-request")
    suspend fun requestRefund(@Path("id") id: String, @Body body: ReasonRequest): Envelope<Refund>

    @GET("me/orders")
    suspend fun myOrders(
        @Query("status") status: String? = null,
        @Query("type") type: String? = null,
        @Query("page") page: Int = 1,
    ): Envelope<List<Order>>

    @GET("me/library")
    suspend fun library(@Query("page") page: Int = 1, @Query("page_size") pageSize: Int = 100): Envelope<List<LibraryItem>>

    @GET("me/subscription")
    /** `data` is JSON null when there is no active subscription. */
    suspend fun currentSubscription(): OptionalEnvelope<Subscription>

    @GET("me/subscriptions")
    suspend fun subscriptions(): Envelope<List<Subscription>>

    /** ADR 0024: what the plans and the AI trial open now. */
    @GET("me/access")
    suspend fun access(): Envelope<AccessInfo>

    /** Starts the one free 3-day AI trial; 409 TRIAL_USED when used before. */
    @POST("me/ai-trial")
    suspend fun startAiTrial(): Envelope<AccessInfo>
}

interface ConsultationApi {
    @POST("bookings")
    suspend fun createBooking(@Body body: CreateBookingRequest): Envelope<Booking>

    @GET("me/bookings")
    suspend fun myBookings(@Query("scope") scope: String? = null, @Query("status") status: String? = null): Envelope<List<Booking>>

    @GET("bookings/{id}")
    suspend fun booking(@Path("id") id: String): Envelope<Booking>

    @POST("bookings/{id}/cancel")
    suspend fun cancel(@Path("id") id: String, @Body body: ReasonRequest): Envelope<Booking>

    @POST("bookings/{id}/reschedule")
    suspend fun reschedule(@Path("id") id: String, @Body body: RescheduleRequest): Envelope<Booking>

    @POST("bookings/{id}/review")
    /** Returns the updated Booking (with `review` filled), not a Review. */
    suspend fun review(@Path("id") id: String, @Body body: ReviewRequest): Envelope<Booking>
}

/**
 * In-app consultation chat sessions (TT-031, ADR 0019; docs/api/api.md "Consultation sessions"). The backend
 * enforces every rule (participant, CONFIRMED, window, expiry); 409 `BOOKING_NOT_CONFIRMED`,
 * `SESSION_WINDOW_CLOSED`, `SESSION_ENDED`.
 */
interface ConsultationSessionApi {
    /** 201 new session, 200 the existing ACTIVE one (join). Raw [Response] so the caller can tell them apart. */
    @POST("bookings/{id}/sessions")
    suspend fun start(@Path("id") bookingId: String): Response<Envelope<ConsultationSession>>

    /** Newest first, at most 100; plain array without `meta`. */
    @GET("bookings/{id}/sessions")
    suspend fun sessions(@Path("id") bookingId: String): Envelope<List<ConsultationSession>>

    @GET("consultation-sessions/{id}")
    suspend fun session(@Path("id") sessionId: String): Envelope<ConsultationSession>

    @POST("consultation-sessions/{id}/heartbeat")
    suspend fun heartbeat(@Path("id") sessionId: String): Envelope<ConsultationSession>

    /** Idempotent: an ended session is returned unchanged. */
    @POST("consultation-sessions/{id}/end")
    suspend fun end(@Path("id") sessionId: String, @Body body: EndSessionRequest): Envelope<ConsultationSession>

    /** Ascending `seq`, `seq > after_seq`; readable after the end. */
    @GET("consultation-sessions/{id}/messages")
    suspend fun messages(
        @Path("id") sessionId: String,
        @Query("after_seq") afterSeq: Long = 0,
        @Query("limit") limit: Int = 100,
    ): Envelope<List<ConsultationMessage>>

    @POST("consultation-sessions/{id}/messages")
    suspend fun send(@Path("id") sessionId: String, @Body body: SendMessageRequest): Envelope<ConsultationMessage>

    /** TT-048: LiveKit token for a Video Call session (ACTIVE session of a VIDEO_CALL/BOTH booking only). */
    @POST("consultation-sessions/{id}/video")
    suspend fun video(@Path("id") sessionId: String): Envelope<ConsultationVideo>
}

interface NotificationApi {
    @GET("notifications")
    suspend fun list(@Query("unread_only") unreadOnly: Boolean? = null, @Query("page") page: Int = 1): Envelope<List<Notification>>

    @GET("notifications/unread-count")
    suspend fun unreadCount(): Envelope<UnreadCount>

    @POST("notifications/{id}/read")
    suspend fun markRead(@Path("id") id: String): Response<Unit>

    @POST("notifications/read-all")
    suspend fun markAllRead(): Envelope<ReadAllResult>

    @GET("notifications/preferences")
    suspend fun preferences(): Envelope<NotificationPreferences>

    @PUT("notifications/preferences")
    suspend fun updatePreferences(@Body body: UpdatePreferencesRequest): Envelope<NotificationPreferences>

    @POST("devices")
    suspend fun registerDevice(@Body body: DeviceRequest): Response<Unit>

    @DELETE("devices/{token}")
    suspend fun deleteDevice(@Path("token") token: String): Response<Unit>
}
