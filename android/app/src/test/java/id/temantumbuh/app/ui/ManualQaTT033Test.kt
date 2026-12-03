package id.temantumbuh.app.ui

import androidx.compose.ui.graphics.Color
import id.temantumbuh.app.R
import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.data.demo.MergedOrder
import id.temantumbuh.app.data.demo.OrderStatusGroup
import id.temantumbuh.app.domain.model.CreateOrderRequest
import id.temantumbuh.app.domain.model.Order
import id.temantumbuh.app.domain.payment.PaymentStatusUi
import id.temantumbuh.app.inEn
import id.temantumbuh.app.inId
import id.temantumbuh.app.ui.account.CustomNeedResult
import id.temantumbuh.app.ui.account.addCustomNeed
import id.temantumbuh.app.ui.account.compactNeedsText
import id.temantumbuh.app.ui.account.takeWholeCodePoints
import id.temantumbuh.app.ui.commerce.ORDER_STATUS_OPTIONS
import id.temantumbuh.app.ui.commerce.OrderGateway
import id.temantumbuh.app.ui.commerce.OrderHistoryFilters
import id.temantumbuh.app.ui.commerce.OrderStatusViewModel
import id.temantumbuh.app.ui.commerce.orderHistorySummary
import id.temantumbuh.app.ui.commerce.refreshFailureNotice
import id.temantumbuh.app.ui.commerce.visibleOrders
import id.temantumbuh.app.ui.common.UiState
import id.temantumbuh.app.ui.common.UiText
import id.temantumbuh.app.ui.components.DatePreset
import id.temantumbuh.app.ui.components.DateRangeSelection
import id.temantumbuh.app.ui.components.dateFilterLabel
import id.temantumbuh.app.ui.home.OBJECT_ART_KEYS
import id.temantumbuh.app.ui.home.VOCABULARY_ART_KEYS
import id.temantumbuh.app.ui.home.objectArtKey
import id.temantumbuh.app.ui.home.objectArtVector
import id.temantumbuh.app.ui.learning.countingArtKey
import id.temantumbuh.app.ui.learning.learningArtKey
import id.temantumbuh.app.ui.theme.TtIllustration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

/** TT-033: manual QA round 2 (vocabulary art, child form helpers, transaction history, payment status fallback). */
@OptIn(ExperimentalCoroutinesApi::class)
class ManualQaTT033Test {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    // ------------------------------------------------------------ 1. vocabulary pictures

    /** Seed key, Indonesian word, English word, art key (seed: backend/internal/seed, contract fixture). */
    private val vocabulary = listOf(
        listOf("makan", "Makan", "Eat", "makan"),
        listOf("minum", "Minum", "Drink", "minum"),
        listOf("tidur", "Tidur", "Sleep", "tidur"),
        listOf("main", "Bermain", "Play", "bermain"),
        listOf("senang", "Senang", "Happy", "senang"),
        listOf("besar", "Besar", "Big", "besar"),
        listOf("kecil", "Kecil", "Small", "kecil"),
        listOf("merah", "Merah", "Red", "merah"),
    )

    @Test
    fun `all eight vocabulary words map to a drawing in both languages, case insensitive`() {
        vocabulary.forEach { (key, id, en, art) ->
            assertEquals(key, art, objectArtKey(key))
            assertEquals(id, art, objectArtKey(id))
            assertEquals(en, art, objectArtKey(en))
            assertEquals(id, art, objectArtKey(" ${id.uppercase()} "))
            assertEquals(en, art, objectArtKey(en.lowercase()))
        }
        assertEquals(vocabulary.map { it[3] }, VOCABULARY_ART_KEYS)
        assertEquals(8, VOCABULARY_ART_KEYS.toSet().size)
        assertTrue(VOCABULARY_ART_KEYS.none { it in OBJECT_ART_KEYS })
        VOCABULARY_ART_KEYS.forEach { k ->
            val v = objectArtVector(k)
            assertEquals("tt_art_$k", v.name)
            assertTrue(k, v.root.size > 4) // more than the four-path placeholder
        }
    }

    @Test
    fun `learning card and path use the drawing for VOCABULARY, from the API key or the word (local cache)`() {
        vocabulary.forEach { (key, id, en, art) ->
            assertEquals(art, learningArtKey("VOCABULARY", key, id, en))
            // A cached item without a server key falls back to its words.
            assertEquals(art, learningArtKey("VOCABULARY", "c-uuid", id))
            assertEquals(art, learningArtKey("VOCABULARY", "c-uuid", null, en))
        }
        assertNull("unknown word: no drawing, the card keeps its text", learningArtKey("VOCABULARY", "x", "Lompat"))
        // NUMBER, LETTER and OBJECT behaviour is unchanged.
        assertNull(learningArtKey("NUMBER", "3", "Tiga"))
        assertNull(learningArtKey("LETTER", "A", "Apel"))
        assertEquals("robot", learningArtKey("OBJECT", "robot"))
        assertEquals("apple", learningArtKey("OBJECT", "apple"))
        assertEquals("apel", countingArtKey("Tiga apel"))
        assertEquals("kupu-kupu", countingArtKey("Nine butterflies"))
    }

    @Test
    fun `review M-1 Merah uses the illustration-only Art Red, distinct from terracotta`() {
        assertEquals(Color(0xFFD64541), TtIllustration.red)
        assertTrue(TtIllustration.red != TtIllustration.terracotta)
    }

    // ------------------------------------------------------------ 3. child form helpers

    @Test
    fun `selected needs are shown as compact text`() {
        assertEquals("", compactNeedsText(emptyList()))
        assertEquals("Angka", compactNeedsText(listOf("Angka")))
        assertEquals("Angka, Huruf", compactNeedsText(listOf("Angka", "Huruf")))
        assertEquals("Angka, Huruf +2", compactNeedsText(listOf("Angka", "Huruf", "Benda", "Lagu")))
    }

    @Test
    fun `custom need is trimmed, max 60 characters, no duplicates, at most 10 needs`() {
        assertEquals(listOf("Angka", "Lagu anak") to CustomNeedResult.ADDED, addCustomNeed(listOf("Angka"), "  Lagu anak "))
        assertEquals(CustomNeedResult.EMPTY, addCustomNeed(listOf("Angka"), "   ").second)
        assertEquals(listOf("Angka") to CustomNeedResult.DUPLICATE, addCustomNeed(listOf("Angka"), " ANGKA "))
        assertEquals(CustomNeedResult.ADDED, addCustomNeed(emptyList(), "x".repeat(60)).second)
        assertEquals(CustomNeedResult.TOO_LONG, addCustomNeed(emptyList(), "x".repeat(61)).second)
        val ten = (1..10).map { "n$it" }
        assertEquals(ten to CustomNeedResult.LIMIT, addCustomNeed(ten, "baru"))
    }

    @Test
    fun `review L-5 custom need input is cut by whole code points, never splitting an emoji`() {
        val emoji = String(Character.toChars(0x1F34E)) // one code point, two UTF-16 units
        assertEquals("x".repeat(59), takeWholeCodePoints("x".repeat(59) + emoji, 60))
        assertEquals("x".repeat(58) + emoji, takeWholeCodePoints("x".repeat(58) + emoji + "y", 60))
        assertEquals("abc", takeWholeCodePoints("abc", 60))
        assertEquals("", takeWholeCodePoints(emoji, 1))
    }

    // ------------------------------------------------------------ 4. transaction history

    private fun row(id: String, type: String, status: String, amount: Long, created: String) =
        MergedOrder(Order(id = id, orderCode = id, type = type, status = status, totalAmount = amount, createdAt = created), isSimulated = false)

    private val rows = listOf(
        row("o1", "MATERIAL", "PAID", 15_000, "2026-11-12T03:00:00Z"),
        row("o2", "CONSULTATION", "REFUNDED", 60_000, "2026-11-24T03:00:00Z"),
        row("o3", "MATERIAL", "EXPIRED", 22_000, "2026-11-23T03:00:00Z"),
        row("o4", "SUBSCRIPTION", "PAID", 49_000, "2026-10-11T03:00:00Z"),
        row("o5", "MATERIAL", "PENDING", 30_000, "2026-11-28T03:00:00Z"),
    )
    private val today = LocalDate.of(2026, 11, 29)

    @Test
    fun `date range filter and Semua tanggal really filter`() {
        val all = DateRangeSelection()
        assertEquals(5, visibleOrders(rows, OrderHistoryFilters(range = all), today).size)
        val nov20to25 = DateRangeSelection.custom(LocalDate.of(2026, 11, 25), LocalDate.of(2026, 11, 20)) // swapped bounds
        assertEquals(listOf("o2", "o3"), visibleOrders(rows, OrderHistoryFilters(range = nov20to25), today).map { it.order.id })
        val oneDay = DateRangeSelection.custom(LocalDate.of(2026, 10, 11), LocalDate.of(2026, 10, 11))
        assertEquals(listOf("o4"), visibleOrders(rows, OrderHistoryFilters(range = oneDay), today).map { it.order.id })
        assertTrue(OrderHistoryFilters(range = oneDay).active)
        assertFalse(OrderHistoryFilters(range = DateRangeSelection(DatePreset.ALL)).active)
        assertEquals("Semua tanggal", dateFilterLabel(all, today).inId)
        assertEquals("All dates", dateFilterLabel(all, today).inEn)
        assertTrue(dateFilterLabel(nov20to25, today).inId.contains("20"))
    }

    @Test
    fun `status dropdown filters each group and combines with type and date`() {
        assertEquals(listOf(null, OrderStatusGroup.SUCCESS, OrderStatusGroup.PENDING, OrderStatusGroup.FAILED, OrderStatusGroup.REFUNDED), ORDER_STATUS_OPTIONS.map { it.first })
        fun ids(f: OrderHistoryFilters) = visibleOrders(rows, f, today).map { it.order.id }
        assertEquals(listOf("o1", "o4"), ids(OrderHistoryFilters(status = OrderStatusGroup.SUCCESS)))
        assertEquals(listOf("o5"), ids(OrderHistoryFilters(status = OrderStatusGroup.PENDING)))
        assertEquals(listOf("o3"), ids(OrderHistoryFilters(status = OrderStatusGroup.FAILED)))
        assertEquals(listOf("o2"), ids(OrderHistoryFilters(status = OrderStatusGroup.REFUNDED)))
        val nov = DateRangeSelection.custom(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30))
        assertEquals(listOf("o1"), ids(OrderHistoryFilters(status = OrderStatusGroup.SUCCESS, type = "MATERIAL", range = nov)))
        assertEquals(emptyList<String>(), ids(OrderHistoryFilters(status = OrderStatusGroup.SUCCESS, type = "CONSULTATION")))
    }

    @Test
    fun `summary counts the filtered rows and only server PAID amounts`() {
        val success = visibleOrders(rows, OrderHistoryFilters(status = OrderStatusGroup.SUCCESS), today)
        val text = orderHistorySummary(success).inId
        assertTrue(text, text.contains("2"))
        assertTrue(text, text.contains("64.000"))
        val pending = orderHistorySummary(visibleOrders(rows, OrderHistoryFilters(status = OrderStatusGroup.PENDING), today)).inId
        assertTrue(pending, pending.contains("Rp") && pending.contains("0"))
        assertFalse(pending, pending.contains("30.000"))
    }

    // ------------------------------------------------------------ 5. payment status fallback

    private class Gateway(
        var refresh: Result<Order>,
        var get: Result<Order>,
    ) : OrderGateway {
        var gets = 0
        override suspend fun createOrder(request: CreateOrderRequest) = get
        override suspend fun order(id: String): Result<Order> { gets++; return get }
        override suspend fun refreshStatus(id: String) = refresh
    }

    private fun order(status: String) = Order(id = "o1", orderCode = "TT-1", type = "MATERIAL", status = status, totalAmount = 10_000)
    private fun api(code: String, http: Int = 503) = AppError.Api(http, code, "x")

    @Test
    fun `PAYMENT_NOT_CONFIGURED shows the server order with a notice, no retry, never paid`() = runTest(dispatcher) {
        val gw = Gateway(Result.failure(api("PAYMENT_NOT_CONFIGURED")), Result.success(order("PENDING")))
        val vm = OrderStatusViewModel("o1", gw)
        vm.refresh(); advanceUntilIdle()
        val s = vm.state.value
        assertTrue((s.status as UiState.Success).data is PaymentStatusUi.Pending)
        assertEquals(1, gw.gets)
        assertFalse(s.refreshNotice!!.canRetry)
        assertTrue(s.refreshNotice!!.text.inId.contains("belum aktif di server"))
        assertNull(s.message)
    }

    @Test
    fun `network or other refresh failures fall back to GET with Periksa lagi`() = runTest(dispatcher) {
        listOf<Throwable>(AppError.Offline(), api("PAYMENT_PROVIDER_ERROR", 502), api("INTERNAL", 500), AppError.Unknown(IllegalStateException())).forEach { e ->
            val gw = Gateway(Result.failure(e), Result.success(order("EXPIRED")))
            val vm = OrderStatusViewModel("o1", gw)
            vm.refresh(); advanceUntilIdle()
            val s = vm.state.value
            assertTrue(e.toString(), (s.status as UiState.Success).data is PaymentStatusUi.Failed)
            assertTrue(s.refreshNotice!!.canRetry)
            assertTrue(s.refreshNotice!!.text.inId.contains("belum bisa diperiksa"))
            // "Periksa lagi" succeeds: the notice goes away and the refreshed server status is shown.
            gw.refresh = Result.success(order("PAID"))
            vm.refresh(); advanceUntilIdle()
            assertNull(vm.state.value.refreshNotice)
            assertTrue((vm.state.value.status as UiState.Success).data is PaymentStatusUi.Paid)
        }
    }

    @Test
    fun `only when GET also fails the error state is shown, and a shown order is kept`() = runTest(dispatcher) {
        val gw = Gateway(Result.failure(api("PAYMENT_NOT_CONFIGURED")), Result.failure(AppError.Offline()))
        val vm = OrderStatusViewModel("o1", gw)
        vm.refresh(); advanceUntilIdle()
        assertTrue(vm.state.value.status is UiState.Error)
        assertNull(vm.state.value.refreshNotice)
        // Once an order was shown, a later double failure keeps it (never switched to paid) with the notice.
        gw.get = Result.success(order("PENDING"))
        vm.refresh(); advanceUntilIdle()
        gw.get = Result.failure(AppError.Offline())
        gw.refresh = Result.failure(AppError.Offline())
        vm.refresh(); advanceUntilIdle()
        assertTrue((vm.state.value.status as UiState.Success).data is PaymentStatusUi.Pending)
        assertTrue(vm.state.value.refreshNotice!!.canRetry)
    }

    @Test
    fun `refresh failure notice texts exist in both languages (review L-6 wording)`() {
        assertTrue(refreshFailureNotice(api("PAYMENT_NOT_CONFIGURED")).text.inEn.startsWith("Showing the latest order details from the server."))
        assertTrue(refreshFailureNotice(AppError.Offline()).text.inEn.contains("couldn't be checked right now"))
        assertEquals("Check again", UiText.res(R.string.order_check_again).inEn)
    }
}
