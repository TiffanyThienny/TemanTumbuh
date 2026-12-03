package id.temantumbuh.app.data.demo

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/*
 * Client-side filter, date-range and sort helpers for lists whose endpoints have no such parameters
 * (learning history, orders, bookings). Pure functions; work for demo and non-demo data alike.
 */

/** Inclusive local-date range; a null bound is open. */
data class DateRange(val from: LocalDate? = null, val to: LocalDate? = null) {
    val isOpen: Boolean get() = from == null && to == null

    fun contains(instant: Instant?, zone: ZoneId): Boolean {
        if (isOpen) return true
        val date = instant?.atZone(zone)?.toLocalDate() ?: return false
        return (from == null || !date.isBefore(from)) && (to == null || !date.isAfter(to))
    }

    companion object {
        val ALL = DateRange()
        /** The last [days] days including [today]. */
        fun lastDays(days: Int, today: LocalDate) = DateRange(today.minusDays((days - 1).toLong()), today)
    }
}

enum class DateSort { NEWEST_FIRST, OLDEST_FIRST }

enum class OrderSort { NEWEST_FIRST, OLDEST_FIRST, AMOUNT_HIGH_FIRST, AMOUNT_LOW_FIRST }

enum class OrderStatusGroup { SUCCESS, PENDING, FAILED, REFUNDED }

/** Groups order statuses for filter chips. A simulated success is SUCCESS but still labelled "Simulasi". */
fun orderStatusGroup(status: String): OrderStatusGroup = when (status) {
    "PAID", SimOrder.STATUS_SIMULATED_PAID -> OrderStatusGroup.SUCCESS
    "PENDING" -> OrderStatusGroup.PENDING
    "REFUNDED" -> OrderStatusGroup.REFUNDED
    else -> OrderStatusGroup.FAILED
}

/** Empty sets mean "all". [simulated]: null = both, true = only simulated, false = only server. */
data class OrderFilter(
    val types: Set<String> = emptySet(),
    val statusGroups: Set<OrderStatusGroup> = emptySet(),
    val simulated: Boolean? = null,
    val range: DateRange = DateRange.ALL,
    val sort: OrderSort = OrderSort.NEWEST_FIRST,
)

data class BookingFilter(
    val statuses: Set<String> = emptySet(),
    /** Case-insensitive match on teacher name or service title. */
    val query: String? = null,
    val childProfileId: String? = null,
    val simulated: Boolean? = null,
    val range: DateRange = DateRange.ALL,
    /** Upcoming lists usually use OLDEST_FIRST (soonest first). */
    val sort: DateSort = DateSort.OLDEST_FIRST,
)

data class LearningFilter(
    val categoryCodes: Set<String> = emptySet(),
    /** Null = every entry (server sessions are not linked to a child). */
    val childProfileId: String? = null,
    val simulated: Boolean? = null,
    val range: DateRange = DateRange.ALL,
    val sort: DateSort = DateSort.NEWEST_FIRST,
)

object DemoFilters {

    fun orders(items: List<MergedOrder>, filter: OrderFilter, zone: ZoneId = ZoneId.systemDefault()): List<MergedOrder> {
        val filtered = items.filter { m ->
            (filter.types.isEmpty() || m.order.type in filter.types) &&
                (filter.statusGroups.isEmpty() || orderStatusGroup(m.order.status) in filter.statusGroups) &&
                (filter.simulated == null || m.isSimulated == filter.simulated) &&
                filter.range.contains(parseInstant(m.order.createdAt), zone)
        }
        return when (filter.sort) {
            OrderSort.NEWEST_FIRST -> sortByDate(filtered, DateSort.NEWEST_FIRST) { parseInstant(it.order.createdAt) }
            OrderSort.OLDEST_FIRST -> sortByDate(filtered, DateSort.OLDEST_FIRST) { parseInstant(it.order.createdAt) }
            OrderSort.AMOUNT_HIGH_FIRST -> filtered.sortedByDescending { it.order.totalAmount }
            OrderSort.AMOUNT_LOW_FIRST -> filtered.sortedBy { it.order.totalAmount }
        }
    }

    fun bookings(items: List<MergedBooking>, filter: BookingFilter, zone: ZoneId = ZoneId.systemDefault()): List<MergedBooking> {
        val q = filter.query?.trim()?.lowercase().orEmpty()
        val filtered = items.filter { m ->
            val b = m.booking
            (filter.statuses.isEmpty() || b.status in filter.statuses) &&
                (q.isEmpty() || b.teacher?.name.orEmpty().lowercase().contains(q) ||
                    b.service?.title.orEmpty().lowercase().contains(q)) &&
                (filter.childProfileId == null || m.childProfileId == filter.childProfileId) &&
                (filter.simulated == null || m.showSimulationLabel == filter.simulated) &&
                filter.range.contains(parseInstant(b.startAt), zone)
        }
        return sortByDate(filtered, filter.sort) { parseInstant(it.booking.startAt) }
    }

    fun learning(
        items: List<LearningHistoryEntry>,
        filter: LearningFilter,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<LearningHistoryEntry> {
        val filtered = items.filter { e ->
            (filter.categoryCodes.isEmpty() || e.categoryCodes.any { it in filter.categoryCodes }) &&
                (filter.childProfileId == null || e.childProfileId == null || e.childProfileId == filter.childProfileId) &&
                (filter.simulated == null || e.isSimulated == filter.simulated) &&
                filter.range.contains(parseInstant(e.at), zone)
        }
        return sortByDate(filtered, filter.sort) { parseInstant(it.at) }
    }

    /** Groups bookings by local start date (calendar view), each day sorted by start time. */
    fun bookingsByDate(items: List<MergedBooking>, zone: ZoneId = ZoneId.systemDefault()): Map<LocalDate, List<MergedBooking>> =
        items.mapNotNull { m -> parseInstant(m.booking.startAt)?.let { it.atZone(zone).toLocalDate() to m } }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, list) -> sortByDate(list, DateSort.OLDEST_FIRST) { parseInstant(it.booking.startAt) } }
            .toSortedMap()

    /** Stable sort by date; items without a parseable date go last in both directions. */
    fun <T> sortByDate(items: List<T>, sort: DateSort, instantOf: (T) -> Instant?): List<T> {
        val (dated, undated) = items.partition { instantOf(it) != null }
        val sorted = when (sort) {
            DateSort.NEWEST_FIRST -> dated.sortedByDescending { instantOf(it) }
            DateSort.OLDEST_FIRST -> dated.sortedBy { instantOf(it) }
        }
        return sorted + undated
    }
}
