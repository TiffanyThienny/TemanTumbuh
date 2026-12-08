package id.temantumbuh.app.ui.account

import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.inId
import id.temantumbuh.app.inEn
import id.temantumbuh.app.data.demo.ChildErrorCodes
import id.temantumbuh.app.data.demo.ChildProfile
import id.temantumbuh.app.data.demo.ChildProfileRemote
import id.temantumbuh.app.data.demo.ChildProfileView
import id.temantumbuh.app.data.demo.ChildSelectionStore
import id.temantumbuh.app.data.demo.DemoClock
import id.temantumbuh.app.data.demo.DemoMode
import id.temantumbuh.app.data.demo.DemoServerReads
import id.temantumbuh.app.data.demo.DemoServices
import id.temantumbuh.app.data.demo.pickSessionChild
import id.temantumbuh.app.domain.model.Booking
import id.temantumbuh.app.domain.model.LearningSession
import id.temantumbuh.app.domain.model.LibraryItem
import id.temantumbuh.app.domain.model.Order
import id.temantumbuh.app.domain.model.Plan
import id.temantumbuh.app.domain.model.Subscription
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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
import java.time.Instant
import java.time.ZoneId

/** TT-030 / ADR 0018 (amended in TT-033): server child profiles, the Premium gate and the offer's status logic. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChildPremiumTT030Test {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setUp() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    private val clock = DemoClock({ Instant.parse("2026-12-01T03:00:00Z").toEpochMilli() }, ZoneId.of("Asia/Jakarta"))

    private fun view(id: String, locked: Boolean = false, created: Long = 0) =
        ChildProfileView(ChildProfile(id, id.replaceFirstChar { it.uppercase() }, 2021, createdAtMillis = created), estimatedAge = 5, ageNotice = false, locked = locked)

    // ---- pure rules

    @Test
    fun `TT-043 add button shows Premium only in server mode without an active subscription and with a profile`() {
        val one = listOf(view("a"))
        assertTrue(AccountChildrenUi(serverMode = true, children = one, premium = false).addNeedsPremium)
        assertFalse(AccountChildrenUi(serverMode = true, children = one, premium = true).addNeedsPremium)
        assertFalse(AccountChildrenUi(serverMode = true, children = one, premium = null).addNeedsPremium)
        assertFalse(AccountChildrenUi(serverMode = true, children = emptyList(), premium = false).addNeedsPremium)
        assertFalse(AccountChildrenUi(demoEnabled = true, children = one, premium = false).addNeedsPremium)
    }

    @Test
    fun `TT-033 add child gate opens Premium without an active subscription, also for the first profile`() {
        assertEquals(AddChildGate.PREMIUM, addChildGate(false))
        assertEquals(AddChildGate.FORM, addChildGate(true))
        assertEquals("unknown subscription: the server decides", AddChildGate.FORM, addChildGate(null))
    }

    @Test
    fun `only an ACTIVE server subscription counts`() {
        val plan = Plan("p", "Bulanan", price = 49_000, durationDays = 30)
        assertTrue(isActiveSubscription(Subscription("s", plan, "ACTIVE", "2026-12-01T00:00:00Z", "2026-12-31T00:00:00Z")))
        assertFalse(isActiveSubscription(Subscription("s", plan, "EXPIRED", "2026-10-01T00:00:00Z", "2026-10-31T00:00:00Z")))
        assertFalse(isActiveSubscription(null))
    }

    @Test
    fun `TT-033 session child is the selected profile, otherwise the first, a locked flag is ignored`() {
        val list = listOf(view("nara"), view("bima", locked = true), view("sari"))
        assertEquals("sari", pickSessionChild(list, "sari"))
        assertEquals("bima", pickSessionChild(list, "bima"))
        assertEquals("nara", pickSessionChild(list, "gone"))
        assertEquals("nara", pickSessionChild(list, null))
        assertEquals("bima", pickSessionChild(listOf(view("bima", locked = true)), "bima"))
        assertNull(pickSessionChild(emptyList(), null))
    }

    @Test
    fun `offer status never treats a return from Snap as paid`() {
        fun order(status: String, created: String = "2026-12-01T02:00:00Z", type: String = "SUBSCRIPTION") =
            Order(id = status + created, orderCode = "TT", type = type, status = status, totalAmount = 49_000, createdAt = created)
        assertTrue(premiumStatusMessage(order("PENDING")).inId.contains("belum aktif"))
        assertTrue(premiumStatusMessage(order("EXPIRED")).inId.contains("habis"))
        assertTrue(premiumStatusMessage(order("CANCELLED")).inId.contains("dibatalkan"))
        assertTrue(premiumStatusMessage(order("FAILED")).inId.contains("gagal"))
        assertTrue(premiumStatusMessage(order("DENIED")).inId.contains("gagal"))
        assertTrue(premiumStatusMessage(order("PAID")).inId.contains("belum aktif"))
        assertTrue(premiumStatusMessage(null).inId.contains("Belum ada pembayaran"))
        val latest = latestSubscriptionOrder(
            listOf(order("EXPIRED", "2026-11-01T00:00:00Z"), order("PENDING", "2026-12-01T00:00:00Z"), order("PAID", "2026-12-02T00:00:00Z", type = "MATERIAL")),
        )
        assertEquals("PENDING", latest?.status)
    }

    // ---- ChildProfiles in server mode (demo mode off)

    private class FakeRemote : ChildProfileRemote {
        val items = mutableListOf<ChildProfileView>()
        var createError: Throwable? = null
        val calls = mutableListOf<String>()
        override suspend fun list() = Result.success(items.toList())
        override suspend fun create(nickname: String, birthYear: Int, learningNeeds: List<String>): Result<ChildProfileView> {
            calls += "create:$nickname"
            createError?.let { return Result.failure(it) }
            val v = ChildProfileView(ChildProfile("new", nickname, birthYear, learningNeeds, createdAtMillis = 9), 3, false)
            items += v
            return Result.success(v)
        }
        override suspend fun update(id: String, nickname: String, birthYear: Int, learningNeeds: List<String>): Result<ChildProfileView> {
            calls += "update:$id:$nickname"
            val v = ChildProfileView(ChildProfile(id, nickname, birthYear, learningNeeds, createdAtMillis = 1), 3, false)
            items.replaceAll { if (it.profile.id == id) v else it }
            return Result.success(v)
        }
        override suspend fun delete(id: String): Result<Unit> { items.removeAll { it.profile.id == id }; calls += "delete:$id"; return Result.success(Unit) }
    }

    private class MemorySelection(var id: String? = null) : ChildSelectionStore {
        override suspend fun get() = id
        override suspend fun set(id: String?) { this.id = id }
    }

    private object NoServer : DemoServerReads {
        override suspend fun orders() = Result.success(emptyList<Order>())
        override suspend fun library() = Result.success(emptyList<LibraryItem>())
        override suspend fun currentSubscription() = Result.success<Subscription?>(null)
        override suspend fun bookings(scope: String) = Result.success(emptyList<Booking>())
        override suspend fun booking(id: String) = Result.failure<Booking>(AppError.Offline())
        override suspend fun learningSessions() = Result.success(emptyList<LearningSession>())
    }

    @Test
    fun `server mode uses the API and every profile can be selected (TT-033 no locking)`() = runTest(dispatcher) {
        val remote = FakeRemote().apply { items += view("nara"); items += view("bima", locked = true) }
        val sel = MemorySelection("bima")
        val services = DemoServices(DemoMode.Disabled, NoServer, clock, remote, sel)
        assertTrue(services.children.usesServer)
        assertEquals("bima", services.children.selectedId())
        assertEquals("bima", services.children.sessionChildId())
        val missing = services.children.select("gone")
        assertEquals(ChildErrorCodes.NOT_FOUND, (missing.exceptionOrNull() as AppError.Api).code)
        assertTrue(services.children.select("nara").isSuccess)
        assertEquals("nara", sel.id)
        services.children.delete("nara")
        assertNull(sel.id)
        assertEquals(listOf("delete:nara"), remote.calls)
    }

    @Test
    fun `demo mode off without the API keeps profiles unavailable`() = runTest(dispatcher) {
        val services = DemoServices(DemoMode.Disabled, NoServer, clock)
        assertFalse(services.children.available)
        assertNull(services.children.sessionChildId())
        assertTrue(services.children.list().isEmpty())
    }

    // ---- form ViewModel with a server port

    private class ServerPort(
        private val remote: FakeRemote,
        var active: Boolean? = false,
    ) : ChildProfilePort {
        val services = DemoServices(DemoMode.Disabled, NoServer, DemoClock(), remote, MemorySelection())
        override val demoEnabled = false
        override val serverMode = true
        override val changes: StateFlow<Long> = MutableStateFlow(0L)
        override fun currentYear() = 2026
        override suspend fun list() = services.children.list()
        override suspend fun load() = services.children.load()
        override suspend fun selectedId() = services.children.selectedId()
        override suspend fun select(id: String?) = services.children.select(id)
        override suspend fun create(nickname: String, birthYear: Int, learningNeeds: List<String>) = services.children.create(nickname, birthYear, learningNeeds)
        override suspend fun update(id: String, nickname: String, birthYear: Int, learningNeeds: List<String>) = services.children.update(id, nickname, birthYear, learningNeeds)
        override suspend fun delete(id: String) = services.children.delete(id)
        override suspend fun reset() = Result.failure<Unit>(AppError.Api(0, "DEMO_DISABLED", "x"))
        override suspend fun subscriptionActive(): Result<Boolean> = active?.let { Result.success(it) } ?: Result.failure(AppError.Offline())
    }

    @Test
    fun `second profile without subscription opens Premium before the form`() = runTest(dispatcher) {
        val vm = ChildFormViewModel(null, ServerPort(FakeRemote().apply { items += view("nara") }, active = false))
        advanceUntilIdle()
        assertTrue(vm.state.value.needsPremium)
        vm.premiumShown()
        assertFalse(vm.state.value.needsPremium)
    }

    @Test
    fun `first profile without subscription opens the form, second without subscription opens Premium`() = runTest(dispatcher) {
        val first = ChildFormViewModel(null, ServerPort(FakeRemote(), active = false))
        advanceUntilIdle()
        assertFalse(first.state.value.needsPremium)
        val second = ChildFormViewModel(null, ServerPort(FakeRemote().apply { items += view("nara") }, active = false))
        advanceUntilIdle()
        assertTrue(second.state.value.needsPremium)
        val premium = ChildFormViewModel(null, ServerPort(FakeRemote(), active = true))
        advanceUntilIdle()
        assertFalse(premium.state.value.needsPremium)
        assertFalse(premium.state.value.loading)
        val more = ChildFormViewModel(null, ServerPort(FakeRemote().apply { items += view("nara") }, active = true))
        advanceUntilIdle()
        assertFalse(more.state.value.needsPremium)
    }

    @Test
    fun `server 402 on save opens Premium (the server is the authority)`() = runTest(dispatcher) {
        val remote = FakeRemote().apply {
            items += view("nara")
            createError = AppError.Api(402, ChildErrorCodes.LIMIT_REACHED, "Profil anak membutuhkan langganan Premium yang aktif", mapOf("limit" to "0", "requires" to "SUBSCRIPTION"))
        }
        val vm = ChildFormViewModel(null, ServerPort(remote, active = null)) // subscription read failed -> form opens
        advanceUntilIdle()
        assertFalse(vm.state.value.needsPremium)
        vm.setNickname("Bima"); vm.setBirthYear(2023); vm.save(); advanceUntilIdle()
        assertTrue(vm.state.value.needsPremium)
        assertTrue("limit details are not field errors", vm.state.value.errors.isEmpty())
        assertFalse(vm.state.value.finished)
    }

    @Test
    fun `age out of range from the server is shown on the birth year`() = runTest(dispatcher) {
        val remote = FakeRemote().apply { createError = AppError.Api(422, ChildErrorCodes.AGE_OUT_OF_RANGE, "Usia di luar rentang.") }
        val vm = ChildFormViewModel(null, ServerPort(remote, active = true))
        advanceUntilIdle()
        vm.setNickname("Raka"); vm.setBirthYear(2020); vm.save(); advanceUntilIdle()
        assertEquals("Usia di luar rentang.", vm.state.value.errors[CHILD_FIELD_BIRTH_YEAR]?.inId)
    }

    @Test
    fun `TT-033 an existing profile stays editable without a subscription`() = runTest(dispatcher) {
        val remote = FakeRemote().apply { items += view("nara"); items += view("bima", locked = true) }
        val vm = ChildFormViewModel("bima", ServerPort(remote, active = false))
        advanceUntilIdle()
        assertEquals(5, vm.state.value.estimatedAge) // the server's estimate is kept (L-6)
        assertFalse(vm.state.value.needsPremium)
        vm.setNickname("Bimo"); vm.save(); advanceUntilIdle()
        assertTrue(vm.state.value.finished)
        assertEquals(listOf("update:bima:Bimo"), remote.calls)
    }

    @Test
    fun `an open edit form is not reloaded on resume`() = runTest(dispatcher) {
        val remote = FakeRemote().apply { items += view("nara") }
        val vm = ChildFormViewModel("nara", ServerPort(remote))
        advanceUntilIdle()
        vm.setNickname("Nara Putri")
        vm.refreshOnResume(); advanceUntilIdle()
        assertEquals("Nara Putri", vm.state.value.nickname)
    }

    @Test
    fun `form limits match the server contract (review M-3)`() {
        val rules = id.temantumbuh.app.data.demo.ChildProfileRules
        assertTrue(rules.validate("x".repeat(40), 2021, listOf("y".repeat(60)), 2026).isEmpty())
        assertEquals(setOf("nickname"), rules.validate("x".repeat(41), 2021, emptyList(), 2026).keys)
        assertEquals(setOf("learning_needs"), rules.validate("Nara", 2021, listOf("y".repeat(61)), 2026).keys)
    }

    @Test
    fun `the age reads as a plural in English (review L-7)`() {
        assertEquals("±1 year", childAgeText(1).inEn)
        assertEquals("±5 years", childAgeText(5).inEn)
        assertEquals("±5 tahun", childAgeText(5).inId)
    }

    @Test
    fun `TT-033 an existing profile can be deleted without a subscription`() = runTest(dispatcher) {
        val remote = FakeRemote().apply { items += view("nara"); items += view("bima", locked = true) }
        val vm = ChildFormViewModel("bima", ServerPort(remote, active = false))
        advanceUntilIdle()
        vm.delete(); advanceUntilIdle()
        assertTrue(vm.state.value.finished)
        assertEquals(listOf("delete:bima"), remote.calls)
    }

    @Test
    fun `new server profile is created and selected`() = runTest(dispatcher) {
        val port = ServerPort(FakeRemote(), active = true)
        val vm = ChildFormViewModel(null, port)
        advanceUntilIdle()
        vm.setNickname("Sari"); vm.setBirthYear(2023); vm.save(); advanceUntilIdle()
        assertTrue(vm.state.value.finished)
        assertEquals("new", port.selectedId())
    }
}
