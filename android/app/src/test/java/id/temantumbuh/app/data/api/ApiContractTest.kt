package id.temantumbuh.app.data.api

import id.temantumbuh.app.domain.model.CreateBookingRequest
import id.temantumbuh.app.domain.model.CreateOrderRequest
import id.temantumbuh.app.domain.model.DeviceRequest
import id.temantumbuh.app.domain.model.LoginRequest
import id.temantumbuh.app.domain.model.NotificationPreference
import id.temantumbuh.app.domain.model.ReasonRequest
import id.temantumbuh.app.domain.model.ReviewRequest
import id.temantumbuh.app.domain.model.SimulationRequest
import id.temantumbuh.app.domain.model.UpdateMeRequest
import id.temantumbuh.app.domain.model.UpdatePreferencesRequest
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

/**
 * Contract test: decodes JSON captured from the real backend (src/test/resources/contract, tokens redacted)
 * through the same Retrofit + [AppJson] stack as AppContainer, using the production API interfaces.
 * Files under contract/derived/ are built field-for-field from the Go DTOs for states the local
 * environment cannot produce (Midtrans/MongoDB not configured: paid order, subscription, refund, session).
 */
class ApiContractTest {

    private lateinit var server: MockWebServer
    private lateinit var retrofit: Retrofit

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        retrofit = Retrofit.Builder()
            .baseUrl(server.url("/api/v1/"))
            .client(OkHttpClient())
            .addConverterFactory(AppJson.asConverterFactory("application/json".toMediaType()))
            .build()
    }

    @After
    fun tearDown() = server.shutdown()

    private inline fun <reified T> api(): T = retrofit.create(T::class.java)

    private fun sample(name: String): String =
        requireNotNull(javaClass.classLoader!!.getResource("contract/$name.json")) { "missing sample $name" }.readText(Charsets.UTF_8)

    private fun enqueue(name: String, code: Int = 200) {
        server.enqueue(MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(sample(name)))
    }

    private fun enqueueNoContent() = server.enqueue(MockResponse().setResponseCode(204))

    private fun taken(): RecordedRequest = server.takeRequest(1, TimeUnit.SECONDS)!!

    private fun bodyJson(r: RecordedRequest): JsonObject = Json.parseToJsonElement(r.body.readUtf8()).jsonObject

    // ---------- auth / account ----------

    @Test
    fun `auth login payload`() = runBlocking {
        enqueue("auth_login")
        val p = api<AuthApi>().login(LoginRequest("ortu.demo@temantumbuh.local", "x")).data
        assertEquals("PARENT", p.user.role)
        assertNull(p.user.phone)
        assertEquals("Bearer", p.tokens.tokenType)
        assertEquals(900L, p.tokens.expiresIn)
        assertEquals("REDACTED.ACCESS.TOKEN", p.tokens.accessToken)
        assertEquals("/api/v1/auth/login", taken().path)
    }

    /** TT-034: 201 `{user, verification_required, email_sent}` without tokens (built from docs/api/api.md). */
    @Test
    fun `register parent payload has no tokens`() = runBlocking {
        enqueue("register_parent", 201)
        val p = api<AuthApi>().registerParent(
            id.temantumbuh.app.domain.model.RegisterParentRequest("Ibu Ani", "ibu.ani@example.com", "Rahasia#2026", "+6281234567890", "id"),
        ).data
        assertTrue(p.verificationRequired)
        assertTrue(p.emailSent)
        assertNull(p.tokens)
        assertEquals("PARENT", p.user.role)
        assertEquals("+6281234567890", p.user.phone)
        val r = taken()
        assertEquals("/api/v1/auth/register/parent", r.path)
        val body = bodyJson(r)
        assertEquals("id", body["language"]!!.toString().trim('"'))
        assertEquals("+6281234567890", body["phone"]!!.toString().trim('"'))
    }

    @Test
    fun `me and patch me`() = runBlocking {
        enqueue("me"); enqueue("me_patch")
        val a = api<AccountApi>()
        assertEquals("ortu.demo@temantumbuh.local", a.me().data.user.email)
        assertEquals("id", a.updateMe(UpdateMeRequest(name = "Orang Tua Demo")).data.user.language)
        taken()
        val patch = taken()
        assertEquals("PATCH", patch.method)
        assertFalse("nulls must not be sent on PATCH", bodyJson(patch).containsKey("phone"))
    }

    // ---------- learning ----------

    @Test
    fun `learning categories and contents for all categories`() = runBlocking {
        enqueue("learning_categories")
        val learning = api<LearningApi>()
        val cats = learning.categories().data
        assertEquals(listOf("NUMBER", "LETTER", "VOCABULARY", "OBJECT"), cats.map { it.code })
        for (code in listOf("NUMBER", "LETTER", "VOCABULARY", "OBJECT")) {
            enqueue("learning_contents_$code")
            val items = learning.contents(code).data
            assertTrue("$code not empty", items.isNotEmpty())
            assertTrue(items.all { it.categoryCode == code })
        }
        enqueue("learning_contents_NUMBER")
        val three = learning.contents("NUMBER").data.first { it.key == "3" }
        assertEquals(3, three.quantity)
        assertEquals("🍎", three.emoji)
        assertEquals("Tiga", three.wordId)
        enqueue("learning_contents_OBJECT")
        assertNull(learning.contents("OBJECT").data.first().quantity)
    }

    @Test
    fun `learning session json and 503 when MongoDB is absent`() = runBlocking {
        enqueue("derived/session", 201)
        val s = api<LearningApi>().startSession(id.temantumbuh.app.domain.model.StartSessionRequest("GESTURE")).data
        assertEquals(listOf("NUMBER", "GESTURE"), s.categoryCodes)
        assertEquals(2, s.simulatedEvents)
        assertNull(s.endedAt)
        assertNull(s.durationSeconds)

        enqueue("learning_session_start", 503)
        val err = runCatching { api<LearningApi>().startSession(id.temantumbuh.app.domain.model.StartSessionRequest("NUMBER")) }
            .exceptionOrNull()!!.toAppError() as AppError.Api
        assertEquals(503, err.httpStatus)
        assertEquals("SERVICE_UNAVAILABLE", err.code)
    }

    // ---------- simulation ----------

    @Test
    fun `simulation config and results`() = runBlocking {
        enqueue("sim_config"); enqueue("sim_gesture"); enqueue("sim_object")
        val sim = api<SimulationApi>()
        val cfg = sim.config().data
        assertEquals("SIMULATED", cfg.mode)
        assertTrue(cfg.gestureEnabled && cfg.objectEnabled)
        assertEquals(listOf("0", "1", "2", "3", "4", "5"), cfg.gestureLabels.map { it.label })
        assertTrue(cfg.objectLabels.any { it.label == "apple" })
        assertEquals("GESTURE", cfg.gestureLabels.first().kind)

        val g = sim.gesture(SimulationRequest("3")).data
        assertEquals("GESTURE", g.kind)
        assertEquals(3, g.fingerCount)
        assertEquals("NUMBER", g.content?.categoryCode)
        assertFalse(g.eventRecorded)
        val o = sim.detectObject(SimulationRequest("apple")).data
        assertEquals("OBJECT", o.kind)
        assertNull(o.fingerCount)
        assertEquals("Apel", o.content?.display)
        assertEquals("Hasil ini adalah simulasi, bukan prediksi AI sungguhan.", o.disclaimer)

        taken()
        val gestureReq = taken()
        assertEquals("""{"selected_label":"3"}""", gestureReq.body.readUtf8())
    }

    // ---------- catalog ----------

    @Test
    fun `marketplace categories materials and material detail with access`() = runBlocking {
        enqueue("categories_marketplace"); enqueue("materials"); enqueue("material_detail")
        val c = api<CatalogApi>()
        val cats = c.categories().data
        assertTrue(cats.all { it.type == "MARKETPLACE" && it.code == null })
        val list = c.materials()
        assertEquals(1, list.meta?.total)
        val m = c.material(list.data.first().id).data
        assertEquals(15000L, m.price)
        assertEquals("Bu Sari (Demo)", m.teacher?.name)
        assertNull(m.coverUrl)
        val access = assertNotNullAndGet(m.access)
        assertFalse(access.owned || access.viaSubscription || access.canDownload)
        assertEquals("/api/v1/categories?type=MARKETPLACE", taken().path)
    }

    @Test
    fun `teachers detail reviews and slots`() = runBlocking {
        enqueue("teachers"); enqueue("teacher_detail"); enqueue("teacher_reviews"); enqueue("teacher_slots")
        val c = api<CatalogApi>()
        val t = c.teachers().data.single()
        assertEquals("VERIFIED", t.verificationStatus)
        assertEquals(0.0, t.ratingAvg, 0.0)
        val d = c.teacher(t.userId).data
        assertEquals(t.userId, d.profile.userId)
        val svc = d.services.single()
        assertEquals(30, svc.durationMinutes)
        assertEquals(75000L, svc.price)
        assertFalse(svc.isSuspended)
        assertTrue(c.teacherReviews(t.userId).data.isEmpty())
        val slots = c.slots(t.userId, svc.id, "2026-10-23", 7).data
        assertEquals(30, slots.size)
        assertEquals("2026-10-23T02:00:00Z", slots.first().startAt)
        repeat(3) { taken() }
        assertEquals(
            "/api/v1/teachers/${t.userId}/slots?service_id=${svc.id}&from=2026-10-23&days=7",
            taken().path,
        )
    }

    @Test
    fun `subscription plans`() = runBlocking {
        enqueue("plans")
        val plans = api<CatalogApi>().plans().data
        assertEquals(listOf(30, 365), plans.map { it.durationDays })
        assertEquals(49000L, plans.first().price)
    }

    // ---------- commerce ----------

    @Test
    fun `orders library and subscription empty states`() = runBlocking {
        enqueue("my_orders"); enqueue("library"); enqueue("my_subscription"); enqueue("my_subscriptions")
        val c = api<CommerceApi>()
        assertTrue(c.myOrders().data.isEmpty())
        assertTrue(c.library().data.isEmpty())
        assertNull("GET /me/subscription returns data:null when none", c.currentSubscription().data)
        assertTrue(c.subscriptions().data.isEmpty())
    }

    @Test
    fun `order with payment subscription library and refund`() = runBlocking {
        enqueue("derived/order_paid_list"); enqueue("derived/order_pending"); enqueue("derived/subscription")
        enqueue("derived/library"); enqueue("derived/refund", 201)
        val c = api<CommerceApi>()
        val paid = c.myOrders().data.single()
        assertEquals("PAID", paid.status)
        assertEquals("PAID", paid.payment?.status)
        assertNull(paid.payment?.redirectUrl)
        assertEquals("75a8ee89-54d5-4cf0-a1e7-81075002b6c9", paid.items.single().planId)

        val pending = c.order("x").data
        assertEquals("PENDING", pending.payment?.status)
        assertNotNull(pending.payment?.redirectUrl)
        assertNull(pending.paidAt)

        val sub = assertNotNullAndGet(c.currentSubscription().data)
        assertEquals("Bulanan", sub.plan.name)

        val lib = c.library().data.single()
        assertEquals("PURCHASE", lib.source)
        assertTrue(lib.material.access!!.canDownload)

        val refund = c.requestRefund("x", ReasonRequest("uji kontrak")).data
        assertEquals("REQUESTED", refund.status)
        assertEquals(15000L, refund.amount)
        assertEquals("TT-20261023-ABC123", refund.orderCode)
    }

    @Test
    fun `create order 503 payment not configured is mapped`() = runBlocking {
        enqueue("order_material", 503)
        val e = runCatching { api<CommerceApi>().createOrder(CreateOrderRequest("MATERIAL", materialId = "m")) }.exceptionOrNull()
        val err = (e as HttpException).toAppError() as AppError.Api
        assertEquals("PAYMENT_NOT_CONFIGURED", err.code)
        assertEquals("Pembayaran belum dikonfigurasi di server (Midtrans)", err.message)
        val sent = bodyJson(taken())
        assertEquals(setOf("type", "material_id"), sent.keys)
    }

    // ---------- consultation ----------

    @Test
    fun `booking create get list cancel with null review`() = runBlocking {
        enqueue("booking_create", 201); enqueue("booking_get"); enqueue("my_bookings"); enqueue("booking_cancel")
        val c = api<ConsultationApi>()
        val created = c.createBooking(CreateBookingRequest("svc", "2026-10-29T04:30:00Z", "uji")).data
        assertEquals("PENDING_PAYMENT", created.status)
        assertNull(created.review)
        assertNull(created.orderId)
        assertNull(created.paymentStatus)
        assertEquals(75000L, created.price)
        assertNotNull(created.holdExpiresAt)
        assertNull(created.parent?.photoUrl)
        val got = c.booking(created.id).data
        assertEquals("uji kontrak android", got.topicNote)
        assertTrue(c.myBookings().data.isNotEmpty())
        val cancelled = c.cancel(got.id, ReasonRequest("uji kontrak")).data
        assertEquals("CANCELLED", cancelled.status)
        assertEquals("uji kontrak", cancelled.cancelReason)
        assertNull(cancelled.holdExpiresAt)
    }

    @Test
    fun `review returns the updated booking with review`() = runBlocking {
        enqueue("derived/booking_reviewed")
        val b = api<ConsultationApi>().review("x", ReviewRequest(5, "Sangat membantu")).data
        assertEquals("COMPLETED", b.status)
        assertEquals(5, b.review?.rating)
        assertEquals("PAID", b.paymentStatus)
    }

    // ---------- notifications / devices ----------

    @Test
    fun `notification list unread count read all`() = runBlocking {
        enqueue("teacher_notifications"); enqueue("notifications"); enqueue("notifications_unread"); enqueue("notifications_read_all")
        val n = api<NotificationApi>()
        val item = n.list().data.single()
        assertEquals("MATERIAL", item.category)
        assertNull(item.readAt)
        assertNotNull(item.deepLink)
        assertTrue(n.list().data.isEmpty())
        assertEquals(0, n.unreadCount().data.count)
        assertEquals(0, n.markAllRead().data.updated)
    }

    @Test
    fun `notification preferences get and put`() = runBlocking {
        enqueue("prefs_get"); enqueue("prefs_put")
        val n = api<NotificationApi>()
        val prefs = n.preferences().data
        assertFalse(prefs.emailAvailable)
        assertEquals(7, prefs.items.size)
        assertTrue(prefs.items.all { it.pushEnabled && !it.emailEnabled })
        val put = n.updatePreferences(UpdatePreferencesRequest(listOf(NotificationPreference("PAYMENT", true, false)))).data
        assertEquals(7, put.items.size)
        taken()
        val sent = bodyJson(taken())
        assertEquals("PUT body only carries items", setOf("items"), sent.keys)
    }

    @Test
    fun `devices register and delete return 204`() = runBlocking {
        enqueueNoContent(); enqueueNoContent()
        val n = api<NotificationApi>()
        val token = "android-contract-test-token-" + "x".repeat(30)
        n.registerDevice(DeviceRequest(token)).requireSuccess()
        n.deleteDevice(token).requireSuccess()
        assertEquals("""{"token":"$token","platform":"ANDROID"}""", taken().body.readUtf8())
        assertEquals("DELETE", taken().method)
    }

    // ---------- errors ----------

    @Test
    fun `error bodies 422 401 404`() {
        val v = parseApiError(422, sample("error_422"))
        assertEquals("VALIDATION_ERROR", v.code)
        assertEquals("format email tidak valid", v.fieldErrors["email"])
        assertEquals("wajib diisi", v.fieldErrors["name"])
        assertEquals("UNAUTHENTICATED", parseApiError(401, sample("error_401")).code)
        val nf = parseApiError(404, sample("error_404"))
        assertEquals("NOT_FOUND", nf.code)
        assertEquals("Materi tidak ditemukan", nf.message)
        // Non-object details must not lose code/message.
        val odd = parseApiError(409, """{"error":{"code":"CONFLICT","message":"x","details":["a"]}}""")
        assertEquals("CONFLICT", odd.code)
        assertTrue(odd.fieldErrors.isEmpty())
    }

    /** Documents why [CommerceApi.currentSubscription] uses OptionalEnvelope: Retrofit erases `Envelope<X?>` nullability. */
    private interface LegacySubscriptionApi {
        @retrofit2.http.GET("me/subscription")
        suspend fun current(): id.temantumbuh.app.domain.model.Envelope<id.temantumbuh.app.domain.model.Subscription?>
    }

    @Test
    fun `legacy Envelope of nullable type cannot decode data null`() = runBlocking {
        enqueue("my_subscription")
        val failure = runCatching { api<LegacySubscriptionApi>().current() }.exceptionOrNull()
        assertNotNull("Envelope<Subscription?> should fail on {\"data\":null}", failure)
        assertTrue(failure is kotlinx.serialization.SerializationException)
    }

    private fun <T : Any> assertNotNullAndGet(v: T?): T {
        assertNotNull(v)
        return v!!
    }
}
