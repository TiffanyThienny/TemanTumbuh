package id.temantumbuh.app.data.demo

import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.domain.model.Booking
import id.temantumbuh.app.domain.model.LearningSession
import id.temantumbuh.app.domain.model.LibraryItem
import id.temantumbuh.app.domain.model.Material
import id.temantumbuh.app.domain.model.Order
import id.temantumbuh.app.domain.model.PartyRef
import id.temantumbuh.app.domain.model.Plan
import id.temantumbuh.app.domain.model.Service
import id.temantumbuh.app.domain.model.Subscription
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/** TT-027 S1: hybrid services with an in-memory store (no network, no Room). */
class DemoServicesTest {
    private val nowMillis = Instant.parse("2026-11-29T03:00:00Z").toEpochMilli()
    private val clock = DemoClock({ nowMillis }, ZoneId.of("Asia/Jakarta"))

    private class FakeServer(val orderList: List<Order> = emptyList()) : DemoServerReads {
        override suspend fun orders() = Result.success(orderList)
        override suspend fun library() = Result.success(emptyList<LibraryItem>())
        override suspend fun currentSubscription() = Result.success<Subscription?>(null)
        override suspend fun bookings(scope: String) = Result.success(emptyList<Booking>())
        override suspend fun booking(id: String) = Result.failure<Booking>(AppError.Offline())
        override suspend fun learningSessions() = Result.success(emptyList<LearningSession>())
    }

    private class MemoryStore : DemoStore {
        private val flow = MutableStateFlow(0L)
        override val changes: StateFlow<Long> = flow
        val o = mutableListOf<SimOrder>(); val e = mutableListOf<SimEntitlement>(); val b = mutableListOf<SimBooking>()
        val ov = mutableListOf<BookingOverlay>(); val p = mutableListOf<ProgressMark>(); val c = mutableListOf<ChildProfile>()
        var sel: String? = null
        private fun bump() { flow.value++ }
        override suspend fun orders() = o.toList()
        override suspend fun insertOrder(order: SimOrder, entitlement: SimEntitlement?) { o += order; entitlement?.let { e += it }; bump() }
        override suspend fun entitlements() = e.toList()
        override suspend fun bookings() = b.toList()
        override suspend fun upsertBooking(booking: SimBooking, order: SimOrder?) {
            b.removeAll { it.id == booking.id }; b += booking; order?.let { o += it }; bump()
        }
        override suspend fun overlays() = ov.toList()
        override suspend fun upsertOverlay(overlay: BookingOverlay) { ov.removeAll { it.serverBookingId == overlay.serverBookingId }; ov += overlay; bump() }
        override suspend fun progress() = p.toList()
        override suspend fun upsertProgress(mark: ProgressMark) { p.removeAll { it.sameKey(mark) }; p += mark; bump() }
        override suspend fun children() = c.toList()
        override suspend fun upsertChild(child: ChildProfile) { c.removeAll { it.id == child.id }; c += child; bump() }
        override suspend fun deleteChild(id: String) { c.removeAll { it.id == id }; p.removeAll { it.childProfileId == id }; bump() }
        override suspend fun selectedChildId() = sel
        override suspend fun setSelectedChildId(id: String?) { sel = id; bump() }
        override suspend fun reset() { o.clear(); e.clear(); b.clear(); ov.clear(); p.clear(); c.clear(); sel = null; bump() }
        var owner: String? = null
        override suspend fun ownerUserId() = owner
        override suspend fun resetForOwner(userId: String?) { reset(); owner = userId }
    }

    private fun enabled(store: DemoStore) = object : DemoMode {
        override val enabled = true
        override val store: DemoStore = store
        override val writeGuard: Interceptor? = null
    }

    private val material = Material(id = "m1", title = "Huruf A-Z", price = 25_000)

    @Test
    fun disabledPassesServerDataThroughAndRefusesSimulation() = runBlocking {
        val server = FakeServer(listOf(Order("o1", "TT-1", "MATERIAL", "PAID", 1)))
        val services = DemoServices(DemoMode.Disabled, server, clock)
        assertFalse(services.enabled)
        val orders = services.commerce.orders()
        assertEquals(listOf(false), orders.items.map { it.isSimulated })
        val result = services.commerce.simulatePurchase(material)
        assertEquals("DEMO_DISABLED", (result.exceptionOrNull() as AppError.Api).code)
        assertTrue(services.children.list().isEmpty())
        assertTrue(services.children.create("Nara", 2021, emptyList()).isFailure)
        assertTrue(services.reset().isFailure)
    }

    @Test
    fun simulatedPurchaseCreatesTaggedOrderAndEntitlementOnce() = runBlocking {
        val store = MemoryStore()
        val services = DemoServices(enabled(store), FakeServer(), clock)
        val order = services.commerce.simulatePurchase(material).getOrThrow()
        assertEquals("SIM-20261129-0001", order.order.orderCode)
        assertTrue(order.isSimulated)
        assertEquals(listOf("m1"), store.e.map { it.materialId })
        assertTrue(services.library.items().items.single().isSimulated)
        assertTrue(services.commerce.accessFor(material).isSimulated)
        val again = services.commerce.simulatePurchase(material)
        assertEquals("ALREADY_OWNED", (again.exceptionOrNull() as AppError.Api).code)
    }

    @Test
    fun onlyMonthlyOrYearlyPlansCanBeSimulated() = runBlocking {
        val services = DemoServices(enabled(MemoryStore()), FakeServer(), clock)
        // TT-042: monthly and yearly are offered; any other duration is refused.
        assertTrue(services.commerce.simulateSubscription(Plan("q", "Triwulan", price = 150_000, durationDays = 90)).isFailure)
        services.commerce.simulateSubscription(Plan("m", "Bulanan", price = 59_000, durationDays = 30)).getOrThrow()
        assertTrue(services.commerce.currentSubscription().getOrThrow()!!.isSimulated)
    }

    @Test
    fun simulatedBookingCancelAndReschedule() = runBlocking {
        val store = MemoryStore()
        val services = DemoServices(enabled(store), FakeServer(), clock)
        val service = Service(id = "s1", teacherId = "t1", title = "Konsultasi 30 menit", durationMinutes = 30, price = 75_000)
        val start = Instant.parse("2026-12-05T02:00:00Z")
        val booking = services.bookings.simulateBooking(PartyRef("t1", "Bu Sari"), service, start, "Membaca", "seed-nara").getOrThrow()
        assertEquals("WAITING_CONFIRMATION", booking.booking.status)
        assertEquals("2026-12-05T02:30:00Z", booking.booking.endAt)
        assertEquals(SimOrderType.BOOKING, store.o.single().type)
        // Overlapping slot with the same teacher is refused.
        assertTrue(services.bookings.simulateBooking(PartyRef("t1", "Bu Sari"), service, start.plusSeconds(600), null, null).isFailure)

        val moved = services.bookings.simulateReschedule(booking, Instant.parse("2026-12-06T02:00:00Z")).getOrThrow()
        assertEquals("2026-12-05T02:00:00Z", moved.rescheduledFrom)
        assertEquals("2026-12-06T02:30:00Z", moved.booking.endAt)
        val cancelled = services.bookings.simulateCancel(moved, "Anak sakit").getOrThrow()
        assertEquals("CANCELLED", cancelled.booking.status)
        assertEquals(1, services.bookings.bookings(DemoBookings.SCOPE_UPCOMING).items.size)
    }

    @Test
    fun childProfilesFollowAgeRuleAndProgressNeverDowngrades() = runBlocking {
        val store = MemoryStore()
        val services = DemoServices(enabled(store), FakeServer(), clock)
        val nara = services.children.create("Nara", 2021, listOf("Huruf")).getOrThrow()
        assertEquals(5, nara.estimatedAge)
        assertEquals(nara.profile.id, services.children.selectedId())
        val refused = services.children.create("Kakak", 2018, emptyList())
        assertEquals("VALIDATION_ERROR", (refused.exceptionOrNull() as AppError.Api).code)

        // An existing profile that is 8+ is kept with a notice.
        store.c += ChildProfile("old", "Raka", 2017, emptyList(), createdAtMillis = 1)
        assertTrue(services.children.list().first { it.profile.id == "old" }.ageNotice)

        services.learning.markProgress(nara.profile.id, "LETTER", "A", ProgressStatus.DONE).getOrThrow()
        val again = services.learning.markProgress(nara.profile.id, "LETTER", "A", ProgressStatus.IN_PROGRESS).getOrThrow()
        assertEquals(ProgressStatus.DONE, again.status)
        assertEquals(1, services.learning.history().items.size)

        services.children.delete(nara.profile.id).getOrThrow()
        assertTrue(services.learning.progress(nara.profile.id).isEmpty())
    }
}
