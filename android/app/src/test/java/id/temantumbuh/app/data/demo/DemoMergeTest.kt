package id.temantumbuh.app.data.demo

import id.temantumbuh.app.domain.model.Booking
import id.temantumbuh.app.domain.model.LearningSession
import id.temantumbuh.app.domain.model.LibraryItem
import id.temantumbuh.app.domain.model.Material
import id.temantumbuh.app.domain.model.MaterialAccess
import id.temantumbuh.app.domain.model.Order
import id.temantumbuh.app.domain.model.Plan
import id.temantumbuh.app.domain.model.Subscription
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** TT-027 S1: server wins, local records are added on top and tagged as simulated. */
class DemoMergeTest {

    private val now = 1_800_000_000_000L
    private fun simOrder(code: String, type: SimOrderType = SimOrderType.MATERIAL, from: Long? = null, until: Long? = null) =
        SimOrder(code, type, "item-$code", "Judul $code", 25_000, createdAtMillis = now, validFromMillis = from, validUntilMillis = until)

    @Test
    fun ordersServerFirstLocalTaggedAndNeverReplacingServer() {
        val server = listOf(Order("o1", "TT-0001", "MATERIAL", "PAID", 10_000), Order("o2", "SIM-20261129-0001", "MATERIAL", "PAID", 1))
        val local = listOf(simOrder("SIM-20261129-0001"), simOrder("SIM-20261129-0002"))
        val merged = DemoMerge.orders(server, local)
        assertEquals(listOf("TT-0001", "SIM-20261129-0001", "SIM-20261129-0002"), merged.map { it.order.orderCode })
        assertEquals(listOf(false, false, true), merged.map { it.isSimulated })
        // The server record with the colliding code is kept as is.
        assertEquals("PAID", merged[1].order.status)
        assertEquals(SimOrder.STATUS_SIMULATED_PAID, merged[2].order.status)
        assertNull(merged[2].order.payment)
    }

    @Test
    fun bookingOrderMapsToServerConsultationType() {
        val o = simOrder("SIM-20261129-0003", SimOrderType.BOOKING).toOrder()
        assertEquals("CONSULTATION", o.type)
        assertEquals("item-SIM-20261129-0003", o.items.single().bookingId)
    }

    @Test
    fun libraryServerWinsAndSimulatedItemsCannotDownload() {
        val server = listOf(LibraryItem(Material(id = "m1", title = "Server"), source = "PURCHASE"))
        val local = listOf(
            SimEntitlement("m1", "SIM-1", "Local m1", grantedAtMillis = now),
            SimEntitlement("m2", "SIM-2", "Local m2", grantedAtMillis = now),
        )
        val merged = DemoMerge.library(server, local)
        assertEquals(listOf("Server", "Local m2"), merged.map { it.item.material.title })
        assertTrue(merged[0].canDownloadFromServer)
        assertFalse(merged[1].canDownloadFromServer)
        assertTrue(merged[1].isSimulated)
    }

    @Test
    fun accessServerWinsOtherwiseLocal() {
        val owned = Material(id = "m1", title = "A", price = 10, access = MaterialAccess(owned = true, canDownload = true))
        val a = DemoMerge.access(owned, emptyList(), emptyList(), now)
        assertTrue(a.owned); assertFalse(a.isSimulated); assertTrue(a.canDownloadFromServer)

        val notOwned = Material(id = "m2", title = "B", price = 10, subscriptionEligible = true, access = MaterialAccess())
        val b = DemoMerge.access(notOwned, listOf(SimEntitlement("m2", "SIM-1", "B", grantedAtMillis = now)), emptyList(), now)
        assertTrue(b.owned); assertTrue(b.isSimulated); assertFalse(b.canDownloadFromServer)

        val sub = simOrder("SIM-S", SimOrderType.SUBSCRIPTION, from = now - 1, until = now + 1000)
        val c = DemoMerge.access(notOwned, emptyList(), listOf(sub), now)
        assertFalse(c.owned); assertTrue(c.viaSubscription); assertTrue(c.isSimulated); assertTrue(c.hasAccess)

        val expired = simOrder("SIM-E", SimOrderType.SUBSCRIPTION, from = now - 2000, until = now - 1)
        assertFalse(DemoMerge.access(notOwned, emptyList(), listOf(expired), now).hasAccess)
    }

    @Test
    fun subscriptionServerWins() {
        val plan = Plan("p", "Bulanan", price = 49_000, durationDays = 30)
        val server = Subscription("s1", plan, "ACTIVE", "2026-11-01T00:00:00Z", "2026-12-01T00:00:00Z")
        val local = listOf(simOrder("SIM-S", SimOrderType.SUBSCRIPTION, from = now - 1, until = now + 30L * 86_400_000))
        assertFalse(DemoMerge.subscription(server, local, now)!!.isSimulated)
        val merged = DemoMerge.subscription(null, local, now)!!
        assertTrue(merged.isSimulated)
        assertEquals(30, merged.subscription.plan.durationDays)
        assertNull(DemoMerge.subscription(null, emptyList(), now))
    }

    @Test
    fun overlayChangesActiveServerBookingButKeepsServerRecord() {
        val server = Booking(id = "b1", startAt = "2026-12-10T03:00:00Z", endAt = "2026-12-10T04:00:00Z", status = "CONFIRMED")
        val done = Booking(id = "b2", startAt = "2026-11-01T03:00:00Z", endAt = "2026-11-01T04:00:00Z", status = "COMPLETED")
        val overlays = listOf(
            BookingOverlay("b1", cancelled = true, reason = "Sakit", updatedAtMillis = now),
            BookingOverlay("b2", cancelled = true, updatedAtMillis = now),
        )
        val local = SimBooking(
            id = "SIM-BK-1", teacherId = "t", teacherName = "Bu Sari", serviceId = "s", serviceTitle = "Konsultasi",
            durationMinutes = 30, price = 50_000, startAt = "2026-12-11T03:00:00Z", endAt = "2026-12-11T03:30:00Z",
            createdAtMillis = now,
        )
        val merged = DemoMerge.bookings(listOf(server, done), listOf(local), overlays)
        assertEquals(3, merged.size)
        assertEquals("CANCELLED", merged[0].booking.status)
        assertEquals("CONFIRMED", merged[0].server!!.status)
        assertTrue(merged[0].showSimulationLabel)
        // Server terminal status wins over a local overlay.
        assertEquals("COMPLETED", merged[1].booking.status)
        assertFalse(merged[1].showSimulationLabel)
        assertTrue(merged[2].isSimulated)
        assertEquals("Bu Sari", merged[2].booking.teacher!!.name)
    }

    @Test
    fun learningMergesSessionsAndLocalMarks() {
        val sessions = listOf(LearningSession(id = "ls1", categoryCodes = listOf("NUMBER"), startedAt = "2026-11-20T01:00:00Z"))
        val marks = listOf(ProgressMark("seed-nara", "LETTER", "A", ProgressStatus.DONE, now))
        val merged = DemoMerge.learning(sessions, marks)
        assertEquals(listOf(false, true), merged.map { it.isSimulated })
        assertEquals(1, merged[1].activitiesCompleted)
        val progress = DemoMerge.categoryProgress(marks, "seed-nara", "LETTER", 26)
        assertEquals(CategoryProgress("LETTER", 1, 0, 26), progress)
    }
}
