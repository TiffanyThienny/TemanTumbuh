package id.temantumbuh.app.ui.account

import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.inId
import id.temantumbuh.app.data.demo.BookingOverlay
import id.temantumbuh.app.data.demo.ChildProfile
import id.temantumbuh.app.data.demo.DemoClock
import id.temantumbuh.app.data.demo.DemoMode
import id.temantumbuh.app.data.demo.DemoServerReads
import id.temantumbuh.app.data.demo.DemoServices
import id.temantumbuh.app.data.demo.DemoStore
import id.temantumbuh.app.data.demo.DemoWriteGuardPolicy
import id.temantumbuh.app.data.demo.Hybrid
import id.temantumbuh.app.data.demo.MaterialAccessView
import id.temantumbuh.app.data.demo.MergedLibraryItem
import id.temantumbuh.app.data.demo.MergedOrder
import id.temantumbuh.app.data.demo.MergedSubscription
import id.temantumbuh.app.data.demo.ProgressMark
import id.temantumbuh.app.data.demo.ProgressStatus
import id.temantumbuh.app.data.demo.SimBooking
import id.temantumbuh.app.data.demo.SimEntitlement
import id.temantumbuh.app.data.demo.SimOrder
import id.temantumbuh.app.domain.model.Booking
import id.temantumbuh.app.domain.model.LearningSession
import id.temantumbuh.app.domain.model.LibraryItem
import id.temantumbuh.app.domain.model.Material
import id.temantumbuh.app.domain.model.Order
import id.temantumbuh.app.domain.model.Plan
import id.temantumbuh.app.domain.model.Subscription
import id.temantumbuh.app.domain.navigation.Routes
import id.temantumbuh.app.ui.commerce.CommercePort
import id.temantumbuh.app.ui.marketplace.LibraryViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.Interceptor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/** TT-027 S5: Akun child profiles (ADR 0007 rules over the demo layer), demo reset, Materi Saya subscription row. */
@OptIn(ExperimentalCoroutinesApi::class)
class AccountTT027Test {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setUp() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    /** Monday 30 Nov 2026. */
    private val nowMillis = Instant.parse("2026-11-30T03:00:00Z").toEpochMilli()
    private val clock = DemoClock({ nowMillis }, ZoneId.of("Asia/Jakarta"))

    // ---- in-memory demo store (same contract as the debug Room store)

    private class MemoryStore : DemoStore {
        private val flow = MutableStateFlow(0L)
        override val changes: StateFlow<Long> = flow
        val c = mutableListOf<ChildProfile>()
        val p = mutableListOf<ProgressMark>()
        val o = mutableListOf<SimOrder>()
        var sel: String? = null
        var resets = 0
        private fun bump() { flow.value++ }
        fun seed() {
            c.clear()
            c += ChildProfile("seed-nara", "Nara", 2021, listOf("Mengenal huruf"), 1)
            c += ChildProfile("seed-bima", "Bima", 2023, listOf("Kosakata benda sehari-hari"), 2)
            sel = "seed-nara"
        }
        override suspend fun orders() = o.toList()
        override suspend fun insertOrder(order: SimOrder, entitlement: SimEntitlement?) { o += order; bump() }
        override suspend fun entitlements() = emptyList<SimEntitlement>()
        override suspend fun bookings() = emptyList<SimBooking>()
        override suspend fun upsertBooking(booking: SimBooking, order: SimOrder?) = Unit
        override suspend fun overlays() = emptyList<BookingOverlay>()
        override suspend fun upsertOverlay(overlay: BookingOverlay) = Unit
        override suspend fun progress() = p.toList()
        override suspend fun upsertProgress(mark: ProgressMark) { p.removeAll { it.sameKey(mark) }; p += mark; bump() }
        override suspend fun children() = c.toList()
        override suspend fun upsertChild(child: ChildProfile) { c.removeAll { it.id == child.id }; c += child; bump() }
        override suspend fun deleteChild(id: String) {
            c.removeAll { it.id == id }; p.removeAll { it.childProfileId == id }
            if (sel == id) sel = null
            bump()
        }
        override suspend fun selectedChildId() = sel
        override suspend fun setSelectedChildId(id: String?) { sel = id; bump() }
        override suspend fun reset() { o.clear(); p.clear(); seed(); resets++; bump() }
        var owner: String? = null
        override suspend fun ownerUserId() = owner
        override suspend fun resetForOwner(userId: String?) { reset(); owner = userId }
    }

    private object NoServer : DemoServerReads {
        override suspend fun orders() = Result.success(emptyList<Order>())
        override suspend fun library() = Result.success(emptyList<LibraryItem>())
        override suspend fun currentSubscription() = Result.success<Subscription?>(null)
        override suspend fun bookings(scope: String) = Result.success(emptyList<Booking>())
        override suspend fun booking(id: String) = Result.failure<Booking>(AppError.Offline())
        override suspend fun learningSessions() = Result.success(emptyList<LearningSession>())
    }

    /** Port over the real [DemoServices] (real ADR 0007 validation), like ContainerChildProfilePort. */
    private class ServicesPort(private val s: DemoServices, private val clock: DemoClock) : ChildProfilePort {
        override val demoEnabled get() = s.enabled
        override val changes get() = s.changes
        override fun currentYear() = clock.currentYear()
        override suspend fun list() = s.children.list()
        override suspend fun selectedId() = s.children.selectedId()
        override suspend fun select(id: String?) = s.children.select(id)
        override suspend fun create(nickname: String, birthYear: Int, learningNeeds: List<String>) = s.children.create(nickname, birthYear, learningNeeds)
        override suspend fun update(id: String, nickname: String, birthYear: Int, learningNeeds: List<String>) = s.children.update(id, nickname, birthYear, learningNeeds)
        override suspend fun delete(id: String) = s.children.delete(id)
        override suspend fun reset() = s.reset()
    }

    private fun enabledPort(store: MemoryStore = MemoryStore().apply { seed() }): ServicesPort {
        val mode = object : DemoMode {
            override val enabled = true
            override val store: DemoStore = store
            override val writeGuard: Interceptor? = null
        }
        return ServicesPort(DemoServices(mode, NoServer, clock), clock)
    }

    private fun disabledPort() = ServicesPort(DemoServices(DemoMode.Disabled, NoServer, clock), clock)

    // ---- pure helpers

    @Test
    fun `age is shown only as an estimate`() {
        assertEquals("±5 tahun", childAgeText(5).inId)
        assertEquals("±5 tahun · perkiraan", childAgeEstimateText(2021, 2026).inId)
    }

    @Test
    fun `birth year picker offers ages 0 to 7 and keeps a stored older year`() {
        assertEquals((2026 downTo 2019).toList(), birthYearOptions(2026))
        val withOld = birthYearOptions(2026, existingBirthYear = 2017)
        assertEquals(2017, withOld.last())
        assertEquals(9, withOld.size)
        assertEquals(8, birthYearOptions(2026, existingBirthYear = 2021).size)
    }

    @Test
    fun `learning need chips keep stored extras and toggling is case insensitive`() {
        assertEquals(LEARNING_NEED_OPTIONS + "Mengenal huruf", learningNeedChips(listOf("Huruf", "Mengenal huruf")))
        assertEquals(listOf("Angka"), toggledNeeds(listOf("Angka", "huruf"), "Huruf"))
        assertEquals(listOf("Angka", "Huruf"), toggledNeeds(listOf("Angka"), "Huruf"))
        assertEquals(listOf("Angka", "Lagu anak"), needsToSave(listOf("Angka", " "), "  Lagu anak "))
        assertEquals(listOf("Angka"), needsToSave(listOf("Angka"), "angka"))
    }

    @Test
    fun `write guard refusal is recognised`() {
        val refused = AppError.Api(403, DemoWriteGuardPolicy.ERROR_CODE, DemoWriteGuardPolicy.ERROR_MESSAGE)
        assertTrue(isDemoReadOnly(refused))
        assertFalse(isDemoReadOnly(AppError.Api(403, "FORBIDDEN", "x")))
        assertFalse(isDemoReadOnly(null))
    }

    @Test
    fun `child routes`() {
        assertEquals("account/children/new", Routes.CHILD_NEW)
        assertEquals("account/children/seed-nara/edit", Routes.childEdit("seed-nara"))
        assertEquals("account/children/{id}/edit", Routes.CHILD_EDIT)
    }

    // ---- Akun children section

    @Test
    fun `demo disabled shows no profiles and allows no edits`() = runTest(dispatcher) {
        val vm = AccountChildrenViewModel(disabledPort())
        advanceUntilIdle()
        val s = vm.state.value
        assertFalse(s.demoEnabled)
        assertFalse(s.loading)
        assertTrue(s.children.isEmpty())
        vm.reset(); vm.select("x"); advanceUntilIdle()
        assertFalse(vm.state.value.resetting)
        assertNull(vm.state.value.message)

        val form = ChildFormViewModel(null, disabledPort())
        form.setNickname("Nara"); form.setBirthYear(2021); form.save(); advanceUntilIdle()
        assertFalse(form.state.value.finished)
        assertFalse(form.state.value.demoEnabled)
    }

    @Test
    fun `children load with selection and can be switched`() = runTest(dispatcher) {
        val vm = AccountChildrenViewModel(enabledPort())
        advanceUntilIdle()
        val s = vm.state.value
        assertEquals(listOf("Nara", "Bima"), s.children.map { it.profile.nickname })
        assertEquals(listOf(5, 3), s.children.map { it.estimatedAge })
        assertEquals("seed-nara", s.selected?.profile?.id)
        vm.select("seed-bima"); advanceUntilIdle()
        assertEquals("seed-bima", vm.state.value.selectedId)
    }

    @Test
    fun `existing profile at 8 or older is kept with a notice`() = runTest(dispatcher) {
        val store = MemoryStore().apply { seed(); c += ChildProfile("old", "Raka", 2017, emptyList(), 3) }
        val vm = AccountChildrenViewModel(enabledPort(store))
        advanceUntilIdle()
        val raka = vm.state.value.children.single { it.profile.id == "old" }
        assertEquals(9, raka.estimatedAge)
        assertTrue(raka.ageNotice)
    }

    @Test
    fun `reset clears local data reseeds and reports`() = runTest(dispatcher) {
        val store = MemoryStore().apply { seed() }
        val port = enabledPort(store)
        val vm = AccountChildrenViewModel(port)
        advanceUntilIdle()
        port.create("Sari", 2024, emptyList()); advanceUntilIdle()
        assertEquals(3, vm.state.value.children.size) // reloaded through demo.changes
        vm.reset(); advanceUntilIdle()
        assertEquals(1, store.resets)
        assertEquals(listOf("Nara", "Bima"), vm.state.value.children.map { it.profile.nickname })
        assertFalse(vm.state.value.resetting)
        assertFalse(vm.state.value.messageIsError)
        assertTrue(vm.state.value.message!!.inId.contains("direset"))
    }

    // ---- form

    @Test
    fun `new profile validates required fields before saving`() = runTest(dispatcher) {
        val store = MemoryStore().apply { seed() }
        val vm = ChildFormViewModel(null, enabledPort(store))
        vm.save(); advanceUntilIdle()
        val s = vm.state.value
        assertTrue(CHILD_FIELD_NICKNAME in s.errors)
        assertTrue(CHILD_FIELD_BIRTH_YEAR in s.errors)
        assertFalse(s.finished)
        assertEquals(2, store.c.size)
    }

    @Test
    fun `new profile refused at estimated age 8 or older`() = runTest(dispatcher) {
        val store = MemoryStore().apply { seed() }
        val vm = ChildFormViewModel(null, enabledPort(store))
        vm.setNickname("Raka"); vm.setBirthYear(2018); vm.save(); advanceUntilIdle()
        assertEquals("Profil baru hanya untuk perkiraan usia 0 sampai 7 tahun.", vm.state.value.errors[CHILD_FIELD_BIRTH_YEAR]?.inId)
        assertFalse(vm.state.value.finished)
    }

    @Test
    fun `nickname input is capped at the maximum length`() = runTest(dispatcher) {
        val vm = ChildFormViewModel(null, enabledPort())
        vm.setNickname("x".repeat(45))
        assertEquals(id.temantumbuh.app.data.demo.ChildProfileRules.NICKNAME_MAX, vm.state.value.nickname.length)
    }

    @Test
    fun `new profile is saved with needs and selected for learning`() = runTest(dispatcher) {
        val store = MemoryStore().apply { seed() }
        val vm = ChildFormViewModel(null, enabledPort(store))
        vm.setNickname("  Sari "); vm.setBirthYear(2023)
        vm.toggleNeed("Angka"); vm.addCustomNeed("Lagu anak"); vm.addCustomNeed(" Warna ")
        vm.save(); advanceUntilIdle()
        assertTrue(vm.state.value.finished)
        val sari = store.c.single { it.nickname == "Sari" }
        assertEquals(listOf("Angka", "Lagu anak", "Warna"), sari.learningNeeds)
        assertEquals(sari.id, store.sel)
    }

    @Test
    fun `new profile without select keeps the current selection`() = runTest(dispatcher) {
        val store = MemoryStore().apply { seed() }
        val vm = ChildFormViewModel(null, enabledPort(store))
        vm.setNickname("Sari"); vm.setBirthYear(2023); vm.setSelectAfterSave(false)
        vm.save(); advanceUntilIdle()
        assertTrue(vm.state.value.finished)
        assertEquals("seed-nara", store.sel)
    }

    @Test
    fun `edit loads the profile and an unchanged old birth year stays valid`() = runTest(dispatcher) {
        val store = MemoryStore().apply { seed(); c += ChildProfile("old", "Raka", 2017, listOf("Huruf"), 3) }
        val vm = ChildFormViewModel("old", enabledPort(store))
        advanceUntilIdle()
        val s = vm.state.value
        assertTrue(s.isEdit)
        assertEquals("Raka", s.nickname)
        assertEquals(2017, s.birthYear)
        assertTrue(s.ageNotice)
        vm.setNickname("Raka Putra"); vm.save(); advanceUntilIdle()
        assertTrue(vm.state.value.finished)
        assertEquals("Raka Putra", store.c.single { it.id == "old" }.nickname)
    }

    @Test
    fun `edit to another birth year at 8 or older is refused`() = runTest(dispatcher) {
        val store = MemoryStore().apply { seed(); c += ChildProfile("old", "Raka", 2017, emptyList(), 3) }
        val vm = ChildFormViewModel("old", enabledPort(store))
        advanceUntilIdle()
        vm.setBirthYear(2016); vm.save(); advanceUntilIdle()
        assertTrue(CHILD_FIELD_BIRTH_YEAR in vm.state.value.errors)
        assertEquals(2017, store.c.single { it.id == "old" }.birthYear)
    }

    @Test
    fun `unknown profile id shows not found`() = runTest(dispatcher) {
        val vm = ChildFormViewModel("missing", enabledPort())
        advanceUntilIdle()
        assertTrue(vm.state.value.notFound)
    }

    @Test
    fun `deleting the selected profile removes its progress and selects another`() = runTest(dispatcher) {
        val store = MemoryStore().apply {
            seed()
            p += ProgressMark("seed-nara", "LETTERS", "A", ProgressStatus.DONE, 1)
            p += ProgressMark("seed-bima", "LETTERS", "A", ProgressStatus.DONE, 1)
        }
        val vm = ChildFormViewModel("seed-nara", enabledPort(store))
        advanceUntilIdle()
        vm.delete(); advanceUntilIdle()
        assertTrue(vm.state.value.finished)
        assertEquals(listOf("seed-bima"), store.c.map { it.id })
        assertEquals(listOf("seed-bima"), store.p.map { it.childProfileId })
        assertEquals("seed-bima", store.sel)
    }

    // ---- Materi Saya: simulated subscription row (fix 3b)

    private class LibraryPort(private val sub: Result<MergedSubscription?>) : CommercePort {
        override val demoEnabled = true
        override suspend fun material(id: String) = Result.failure<Material>(AppError.Offline())
        override suspend fun plans() = Result.success(emptyList<Plan>())
        override suspend fun accessFor(material: Material) = MaterialAccessView(false, false, false, false)
        override suspend fun accessFor(materials: List<Material>) = emptyMap<String, MaterialAccessView>()
        override suspend fun orders() = Hybrid(emptyList<MergedOrder>())
        override suspend fun library() = Hybrid(emptyList<MergedLibraryItem>())
        override suspend fun currentSubscription() = sub
        override suspend fun subscriptionHistory() = Result.success(emptyList<Subscription>())
        override suspend fun simulatePurchase(material: Material) = Result.failure<MergedOrder>(AppError.Offline())
        override suspend fun simulateSubscription(plan: Plan) = Result.failure<MergedOrder>(AppError.Offline())
    }

    @Test
    fun `library shows a simulated subscription without adding items`() = runTest(dispatcher) {
        val sim = MergedSubscription(
            Subscription("SIM-1", Plan(id = "p-m", name = "Bulanan", price = 49_000, durationDays = 30), "ACTIVE", "2026-11-30T03:00:00Z", "2026-12-30T03:00:00Z"),
            isSimulated = true,
        )
        val vm = LibraryViewModel(LibraryPort(Result.success(sim)))
        advanceUntilIdle()
        assertEquals(true, vm.state.value.subscription?.isSimulated)
        assertTrue(vm.state.value.items.isEmpty())

        val failed = LibraryViewModel(LibraryPort(Result.failure(AppError.Offline())))
        advanceUntilIdle()
        assertNull(failed.state.value.subscription)
        assertFalse(failed.state.value.loading)
    }
}
