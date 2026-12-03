package id.temantumbuh.app.data.demo

import id.temantumbuh.app.domain.model.Booking
import id.temantumbuh.app.domain.model.Order
import id.temantumbuh.app.domain.model.PartyRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** TT-027 S1: client-side filter, date range and sort. */
class DemoFiltersTest {
    private val jakarta = ZoneId.of("Asia/Jakarta")

    private fun order(code: String, createdAt: String?, amount: Long, status: String = "PAID", type: String = "MATERIAL", sim: Boolean = false) =
        MergedOrder(Order(code, code, type, status, amount, createdAt = createdAt), sim)

    @Test
    fun dateRangeIsInclusiveInLocalZone() {
        val range = DateRange(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30))
        // 2026-10-31T18:00Z is 2026-11-01 01:00 in Jakarta.
        assertTrue(range.contains(Instant.parse("2026-10-31T18:00:00Z"), jakarta))
        assertFalse(range.contains(Instant.parse("2026-10-31T16:00:00Z"), jakarta))
        assertTrue(range.contains(Instant.parse("2026-11-30T16:59:59Z"), jakarta))
        assertFalse(range.contains(Instant.parse("2026-11-30T17:00:00Z"), jakarta))
        assertFalse(range.contains(null, jakarta))
        assertTrue(DateRange.ALL.contains(null, jakarta))
        assertEquals(DateRange(LocalDate.of(2026, 11, 23), LocalDate.of(2026, 11, 29)), DateRange.lastDays(7, LocalDate.of(2026, 11, 29)))
    }

    @Test
    fun ordersFilterAndSort() {
        val items = listOf(
            order("a", "2026-11-01T01:00:00Z", 30_000),
            order("b", "2026-11-20T01:00:00+07:00", 10_000, status = "PENDING"),
            order("c", "2026-11-25T01:00:00Z", 50_000, status = SimOrder.STATUS_SIMULATED_PAID, sim = true),
            order("d", null, 5_000, status = "EXPIRED"),
        )
        assertEquals(listOf("c", "b", "a", "d"), DemoFilters.orders(items, OrderFilter(), jakarta).map { it.order.id })
        assertEquals(listOf("a", "b", "c", "d"), DemoFilters.orders(items, OrderFilter(sort = OrderSort.OLDEST_FIRST), jakarta).map { it.order.id })
        assertEquals(listOf("c", "a", "b", "d"), DemoFilters.orders(items, OrderFilter(sort = OrderSort.AMOUNT_HIGH_FIRST), jakarta).map { it.order.id })
        assertEquals(
            listOf("c", "a"),
            DemoFilters.orders(items, OrderFilter(statusGroups = setOf(OrderStatusGroup.SUCCESS)), jakarta).map { it.order.id },
        )
        assertEquals(listOf("c"), DemoFilters.orders(items, OrderFilter(simulated = true), jakarta).map { it.order.id })
        assertEquals(
            listOf("c", "b"),
            DemoFilters.orders(items, OrderFilter(range = DateRange(LocalDate.of(2026, 11, 10), null)), jakarta).map { it.order.id },
        )
    }

    @Test
    fun bookingsFilterSortAndCalendarGrouping() {
        fun b(id: String, start: String, status: String, teacher: String) = MergedBooking(
            Booking(id = id, teacher = PartyRef("t-$teacher", teacher), startAt = start, endAt = start, status = status),
            server = null,
            isSimulated = id.startsWith("SIM"),
        )
        val items = listOf(
            b("x", "2026-12-02T02:00:00Z", "CONFIRMED", "Bu Sari"),
            b("SIM-1", "2026-12-01T02:00:00Z", "WAITING_CONFIRMATION", "Pak Budi"),
            b("y", "2026-12-01T01:00:00Z", "CANCELLED", "Bu Sari"),
        )
        assertEquals(listOf("y", "SIM-1", "x"), DemoFilters.bookings(items, BookingFilter(), jakarta).map { it.booking.id })
        assertEquals(listOf("y", "x"), DemoFilters.bookings(items, BookingFilter(query = "sari"), jakarta).map { it.booking.id })
        assertEquals(listOf("SIM-1"), DemoFilters.bookings(items, BookingFilter(simulated = true), jakarta).map { it.booking.id })
        val byDate = DemoFilters.bookingsByDate(items, jakarta)
        assertEquals(listOf(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 2)), byDate.keys.toList())
        assertEquals(listOf("y", "SIM-1"), byDate.getValue(LocalDate.of(2026, 12, 1)).map { it.booking.id })
    }

    @Test
    fun learningFilterByCategoryChildAndSort() {
        val items = listOf(
            LearningHistoryEntry("s1", listOf("NUMBER"), at = "2026-11-20T01:00:00Z", isSimulated = false),
            LearningHistoryEntry("l1", listOf("LETTER"), at = "2026-11-22T01:00:00Z", childProfileId = "nara", isSimulated = true),
            LearningHistoryEntry("l2", listOf("LETTER"), at = "2026-11-21T01:00:00Z", childProfileId = "bima", isSimulated = true),
        )
        assertEquals(listOf("l1", "l2", "s1"), DemoFilters.learning(items, LearningFilter(), jakarta).map { it.id })
        assertEquals(listOf("l1", "l2"), DemoFilters.learning(items, LearningFilter(categoryCodes = setOf("LETTER")), jakarta).map { it.id })
        // Child filter keeps entries not linked to any child (server sessions).
        assertEquals(listOf("s1", "l1"), DemoFilters.learning(items, LearningFilter(childProfileId = "nara", sort = DateSort.OLDEST_FIRST), jakarta).map { it.id })
    }
}
