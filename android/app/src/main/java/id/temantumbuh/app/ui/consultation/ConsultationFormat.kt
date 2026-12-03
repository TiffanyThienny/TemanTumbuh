package id.temantumbuh.app.ui.consultation

import id.temantumbuh.app.data.demo.BookingFilter
import id.temantumbuh.app.data.demo.DateRange
import id.temantumbuh.app.data.demo.DateSort
import id.temantumbuh.app.data.demo.DemoBookingRules
import id.temantumbuh.app.data.demo.DemoFilters
import id.temantumbuh.app.data.demo.MergedBooking
import id.temantumbuh.app.data.demo.parseInstant
import id.temantumbuh.app.domain.JAKARTA
import id.temantumbuh.app.domain.formatRupiah
import id.temantumbuh.app.domain.model.Booking
import id.temantumbuh.app.domain.model.Service
import id.temantumbuh.app.domain.model.Slot
import id.temantumbuh.app.domain.model.TeacherProfile
import id.temantumbuh.app.ui.components.DatePreset
import id.temantumbuh.app.ui.components.DateRangeSelection
import id.temantumbuh.app.ui.components.statusLabel
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import androidx.annotation.StringRes
import id.temantumbuh.app.domain.AppLocale
import id.temantumbuh.app.ui.components.statusText
import id.temantumbuh.app.R
import id.temantumbuh.app.ui.common.UiText

/*
 * Pure presentation logic of the Konsultasi screens (TT-027 S4, Design A A-11..A-16). Unit-tested on the JVM.
 * Times are shown in WIB (Asia/Jakarta), like the server's slots.
 */

// Day and month names follow the app language (AppLocale, TT-030 A2); ID_LOCALE stays for case folding only.
private val ID_LOCALE = Locale("id", "ID")
private fun fmt(pattern: String) = DateTimeFormatter.ofPattern(pattern, AppLocale.locale)
private val dowShortFmt get() = fmt("EEE")
private val monShortFmt get() = fmt("MMM")
private val dayMonthFmt get() = fmt("d MMMM")
private val fullDayFmt get() = fmt("EEEE, d MMMM")
private val fullDayYearFmt get() = fmt("EEEE, d MMMM yyyy")
private val monthTitleFmt get() = fmt("MMMM yyyy")
private val nextSlotFmt get() = fmt("EEE d MMM, HH:mm")
private val timeFmt get() = fmt("HH:mm")

private fun String.capitalizeId() = replaceFirstChar { if (it.isLowerCase()) it.titlecase(AppLocale.locale) else it.toString() }

// ---------------------------------------------------------------- teachers (A-11, A-12)

private val HONORIFICS = setOf("bu", "ibu", "pak", "bapak", "kak", "bunda", "ayah", "mbak", "mas")

/** Avatar initial: first letter of the name after an honorific ("Bu Ani" -> "A"); "?" for an empty name. */
fun teacherInitial(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { w -> w.any { it.isLetterOrDigit() } }
    val word = words.firstOrNull { it.lowercase(ID_LOCALE).trimEnd('.') !in HONORIFICS } ?: words.firstOrNull() ?: return "?"
    return word.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "?"
}

/** Bookable services of a teacher: active and not suspended. */
fun bookableServices(services: List<Service>): List<Service> = services.filter { it.isActive && !it.isSuspended }

/** The cheapest bookable service, or null. */
fun cheapestService(services: List<Service>): Service? = bookableServices(services).minByOrNull { it.price }

/** "Rp 75.000 / 30 mnt" for the "Mulai" line of a teacher row. */
fun priceFromText(service: Service): UiText = UiText.res(R.string.price_per_minutes, formatRupiah(service.price), service.durationMinutes)

/** "Sen 30 Nov, 09:00" (WIB) for the "Terdekat" line; null when the time cannot be read. */
fun nextSlotText(startAt: String?, zone: ZoneId = JAKARTA): String? =
    parseInstant(startAt)?.atZone(zone)?.format(nextSlotFmt)

/** "3 guru terverifikasi" (the endpoint lists VERIFIED teachers only). */
fun teacherCountText(count: Int): UiText = UiText.plural(R.plurals.teacher_count, count, count)

/**
 * Expertise chips from the loaded teachers: most frequent first, then alphabetical (case-insensitive,
 * first spelling kept). At most [max] chips.
 */
fun expertiseOptions(teachers: List<TeacherProfile>, max: Int = 8): List<String> {
    val counts = linkedMapOf<String, Pair<String, Int>>()
    teachers.forEach { t ->
        t.expertise.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase(ID_LOCALE) }.forEach { e ->
            val key = e.lowercase(ID_LOCALE)
            val cur = counts[key]
            counts[key] = (cur?.first ?: e) to ((cur?.second ?: 0) + 1)
        }
    }
    return counts.values.sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first.lowercase(ID_LOCALE) })
        .take(max).map { it.first }
}

fun matchesExpertise(t: TeacherProfile, expertise: String?): Boolean =
    expertise == null || t.expertise.any { it.trim().equals(expertise.trim(), ignoreCase = true) }

enum class TeacherSort(@StringRes val label: Int) {
    RELEVANCE(R.string.teacher_sort_relevance),
    RATING(R.string.teacher_sort_rating),
    PRICE_LOW(R.string.sort_price_low),
    NAME(R.string.teacher_sort_name),
}

/**
 * Client-side sort (the endpoint has no sort parameter). RELEVANCE keeps the server order. Teachers without a
 * known price go last for PRICE_LOW. Stable.
 */
fun sortTeachers(list: List<TeacherProfile>, sort: TeacherSort, priceOf: (String) -> Long?): List<TeacherProfile> = when (sort) {
    TeacherSort.RELEVANCE -> list
    TeacherSort.RATING -> list.sortedWith(compareByDescending<TeacherProfile> { it.ratingAvg }.thenByDescending { it.ratingCount })
    TeacherSort.PRICE_LOW -> list.sortedWith(compareBy<TeacherProfile> { priceOf(it.userId) == null }.thenBy { priceOf(it.userId) ?: 0L })
    TeacherSort.NAME -> list.sortedBy { it.name.lowercase(ID_LOCALE) }
}

/** "5,0 · 1 ulasan" or "Belum ada ulasan" (Design A rating line, no invented numbers). */
fun ratingLine(avg: Double, count: Int): UiText =
    if (count <= 0) UiText.res(R.string.rating_none_yet) else UiText.plural(R.plurals.rating_line, count, count, "%.1f".format(AppLocale.locale, avg))

// ---------------------------------------------------------------- date and time (A-13)

/** One time option: a free server slot, or a time already taken by one of the parent's own bookings. */
data class SlotOption(val slot: Slot, val mine: Boolean) {
    val selectable: Boolean get() = !mine
}

data class SlotDay(val date: LocalDate, val options: List<SlotOption>) {
    val selectable: Boolean get() = options.any { it.selectable }
    val freeCount: Int get() = options.count { it.selectable }
}

/** The 7-day strip starting [today]. */
fun weekDays(today: LocalDate, count: Int = 7): List<LocalDate> = (0 until count).map { today.plusDays(it.toLong()) }

private fun overlaps(aStart: Instant, aEnd: Instant, bStart: Instant, bEnd: Instant) = aStart.isBefore(bEnd) && bStart.isBefore(aEnd)

/**
 * Builds the strip: [free] are the server's free slots; [own] are the parent's bookings (server + local, the
 * shown times). A free slot overlapping an active own booking is marked "Jadwal Anda" (not selectable). An own
 * active booking with [teacherId] is also listed at its time (the server no longer offers it as free).
 * Slots that already started are dropped. [excludeBookingId] (the booking being rescheduled) does not block
 * neighbouring slots, but its own current start stays marked "Jadwal Anda".
 */
fun buildSlotDays(
    days: List<LocalDate>,
    free: List<Slot>,
    own: List<Booking>,
    teacherId: String,
    nowMillis: Long,
    zone: ZoneId = JAKARTA,
    excludeBookingId: String? = null,
): List<SlotDay> {
    data class Span(val id: String, val start: Instant, val end: Instant, val teacherId: String?, val slot: Slot)
    val active = own.filter { DemoBookingRules.isActive(it.status) }.mapNotNull { b ->
        val s = parseInstant(b.startAt) ?: return@mapNotNull null
        val e = parseInstant(b.endAt) ?: s
        Span(b.id, s, e, b.teacher?.id ?: b.service?.teacherId, Slot(b.startAt, b.endAt))
    }
    val blocking = active.filter { it.id != excludeBookingId }
    val now = Instant.ofEpochMilli(nowMillis)
    return days.map { day ->
        val freeOptions = free.mapNotNull { slot ->
            val s = parseInstant(slot.startAt) ?: return@mapNotNull null
            val e = parseInstant(slot.endAt) ?: s
            if (s.atZone(zone).toLocalDate() != day || !s.isAfter(now)) return@mapNotNull null
            Triple(s, e, slot)
        }
        // The booking being rescheduled keeps its own current time marked (moving to the same start is refused).
        val options = freeOptions.map { (s, e, slot) ->
            s to SlotOption(slot, mine = blocking.any { overlaps(it.start, it.end, s, e) } || active.any { it.id == excludeBookingId && it.start == s })
        }
        val freeStarts = freeOptions.map { it.first }.toSet()
        val mineOnly = active.filter {
            it.teacherId == teacherId && it.start.atZone(zone).toLocalDate() == day && it.start.isAfter(now) && it.start !in freeStarts
        }.map { it.start to SlotOption(it.slot, mine = true) }
        SlotDay(day, (options + mineOnly).sortedBy { it.first }.map { it.second }.distinctBy { it.slot.startAt })
    }
}

/** Small line under the day number: the month, "Jadwal Anda" or "Tidak ada". */
fun slotDayNote(day: SlotDay): UiText = when {
    day.selectable -> UiText.raw(day.date.format(monShortFmt).capitalizeId())
    day.options.any { it.mine } -> UiText.res(R.string.slot_mine)
    else -> UiText.res(R.string.slot_none)
}

fun dayOfWeekShort(date: LocalDate): String = date.format(dowShortFmt).capitalizeId()

/** "Rabu, 2 Desember". */
fun fullDayTitle(date: LocalDate): String = date.format(fullDayFmt).capitalizeId()

/** "Selasa, 1 Desember 2026". */
fun fullDayYear(date: LocalDate): String = date.format(fullDayYearFmt).capitalizeId()

/** TalkBack label of a day button: "Rabu, 2 Desember, 3 jam tersedia" / "..., tidak tersedia". */
fun slotDayA11y(day: SlotDay): UiText = when {
    day.selectable -> UiText.plural(R.plurals.slot_day_free_a11y, day.freeCount, fullDayTitle(day.date), day.freeCount)
    day.options.any { it.mine } -> UiText.res(R.string.slot_day_mine_a11y, fullDayTitle(day.date))
    else -> UiText.res(R.string.slot_day_none_a11y, fullDayTitle(day.date))
}

fun clockTime(value: String?, zone: ZoneId = JAKARTA): String = parseInstant(value)?.atZone(zone)?.format(timeFmt) ?: "-"

/** "10:00–10:30". */
fun timeRange(startAt: String?, endAt: String?, zone: ZoneId = JAKARTA): String = "${clockTime(startAt, zone)}–${clockTime(endAt, zone)}"

/** Footer summary: "Rabu, 2 Desember · 10:00–10:30 WIB", or the prompt when nothing is chosen. */
fun slotSummary(slot: Slot?, zone: ZoneId = JAKARTA): UiText {
    val s = slot?.let { parseInstant(it.startAt) } ?: return UiText.res(R.string.slot_pick_prompt)
    return UiText.raw("${fullDayTitle(s.atZone(zone).toLocalDate())} · ${timeRange(slot.startAt, slot.endAt, zone)} WIB")
}

/** Time of a booking for the confirmation card: "Selasa, 1 Desember 2026" + "10:00–10:30 WIB". */
fun bookingWhen(startAt: String?, endAt: String?, zone: ZoneId = JAKARTA): Pair<String, String> {
    val s = parseInstant(startAt) ?: return "-" to "-"
    return fullDayYear(s.atZone(zone).toLocalDate()) to "${timeRange(startAt, endAt, zone)} WIB"
}

// ---------------------------------------------------------------- schedule (A-15, A-16)

enum class ScheduleTab(@StringRes val label: Int) {
    UPCOMING(R.string.schedule_tab_upcoming), DONE(R.string.schedule_tab_done), CANCELLED(R.string.schedule_tab_cancelled),
}

/** Tab of a booking: cancelled-like statuses, finished ones (or ended), otherwise upcoming. */
fun scheduleTab(b: Booking, nowMillis: Long): ScheduleTab = when (b.status) {
    "CANCELLED", "REJECTED", "EXPIRED" -> ScheduleTab.CANCELLED
    "COMPLETED", "NO_SHOW" -> ScheduleTab.DONE
    else -> {
        val end = parseInstant(b.endAt) ?: parseInstant(b.startAt)
        if (end == null || end.toEpochMilli() >= nowMillis) ScheduleTab.UPCOMING else ScheduleTab.DONE
    }
}

fun scheduleCounts(items: List<MergedBooking>, nowMillis: Long): Map<ScheduleTab, Int> =
    ScheduleTab.entries.associateWith { tab -> items.count { scheduleTab(it.booking, nowMillis) == tab } }

/** Upcoming count for the "Jadwal Saya" entry. */
fun upcomingCount(items: List<MergedBooking>, nowMillis: Long): Int = items.count { scheduleTab(it.booking, nowMillis) == ScheduleTab.UPCOMING }

/** Merges the upcoming and past reads (a booking can move between scopes between the two calls). */
fun mergeScopes(upcoming: List<MergedBooking>, past: List<MergedBooking>): List<MergedBooking> =
    (upcoming + past).distinctBy { it.booking.id }

/** Design A status text of a booking ("Menunggu guru", "Ditolak guru", ...). */
fun bookingStatusText(status: String): UiText = when (status) {
    "WAITING_CONFIRMATION" -> UiText.res(R.string.booking_status_waiting)
    "PENDING_PAYMENT" -> UiText.res(R.string.booking_status_pending_payment)
    "CONFIRMED" -> UiText.res(R.string.status_confirmed)
    "COMPLETED" -> UiText.res(R.string.status_completed)
    "REJECTED" -> UiText.res(R.string.booking_status_rejected)
    "CANCELLED" -> UiText.res(R.string.status_cancelled)
    "NO_SHOW" -> UiText.res(R.string.booking_status_no_show)
    "EXPIRED" -> UiText.res(R.string.status_expired)
    else -> statusText(status)
}

/** Calendar marker group (always paired with the status text in the day list). */
enum class DayMarker { CONFIRMED, WAITING, INACTIVE }

fun dayMarker(status: String): DayMarker = when (status) {
    "CONFIRMED", "COMPLETED" -> DayMarker.CONFIRMED
    "WAITING_CONFIRMATION", "PENDING_PAYMENT" -> DayMarker.WAITING
    else -> DayMarker.INACTIVE
}

/** Month grid, Monday first: leading nulls for the days before the 1st, trailing nulls to a full week. */
fun monthCells(month: YearMonth): List<LocalDate?> {
    val lead = month.atDay(1).dayOfWeek.value - 1
    val days = (1..month.lengthOfMonth()).map { month.atDay(it) }
    val cells: MutableList<LocalDate?> = MutableList<LocalDate?>(lead) { null }
    cells.addAll(days)
    while (cells.size % 7 != 0) cells.add(null)
    return cells
}

/** "Desember 2026". */
fun monthTitle(month: YearMonth): String = month.atDay(1).format(monthTitleFmt).capitalizeId()

/** TalkBack label of a calendar day: "2 Desember, 1 konsultasi" (+ ", hari ini"). */
fun calendarDayA11y(date: LocalDate, count: Int, today: LocalDate): UiText {
    var text: UiText = UiText.raw(date.format(dayMonthFmt))
    if (count > 0) text = UiText.Res(R.string.comma_join, listOf(text, UiText.plural(R.plurals.calendar_day_count, count, count)))
    if (date == today) text = UiText.Res(R.string.comma_join, listOf(text, UiText.res(R.string.calendar_today)))
    return text
}

/** Day list title under the calendar: "Rabu, 2 Desember". */
fun calendarDayTitle(date: LocalDate): String = fullDayTitle(date)

/** Date block of a list row: ("SEL", "1", "Des"). */
fun dateBlock(startAt: String?, zone: ZoneId = JAKARTA): Triple<String, String, String> {
    val d = parseInstant(startAt)?.atZone(zone)?.toLocalDate() ?: return Triple("", "-", "")
    return Triple(d.format(dowShortFmt).uppercase(AppLocale.locale), d.dayOfMonth.toString(), d.format(monShortFmt).capitalizeId())
}

/** Default order per tab: upcoming soonest first, the others newest first. */
fun defaultSort(tab: ScheduleTab): DateSort = if (tab == ScheduleTab.UPCOMING) DateSort.OLDEST_FIRST else DateSort.NEWEST_FIRST

/**
 * Date range of the schedule list: the presets look ahead on the "Mendatang" tab ("7 hari" = today and the
 * next 6 days) and back on the other tabs; a custom range is used as is.
 */
fun bookingRange(selection: DateRangeSelection, tab: ScheduleTab, today: LocalDate): DateRange = when (selection.preset) {
    DatePreset.LAST_7 -> if (tab == ScheduleTab.UPCOMING) DateRange(today, today.plusDays(6)) else DateRange.lastDays(7, today)
    DatePreset.LAST_30 -> if (tab == ScheduleTab.UPCOMING) DateRange(today, today.plusDays(29)) else DateRange.lastDays(30, today)
    DatePreset.ALL -> DateRange.ALL
    DatePreset.CUSTOM -> DateRange(selection.from, selection.to)
}

data class ScheduleFilters(
    val query: String = "",
    val childProfileId: String? = null,
    val simulatedOnly: Boolean = false,
    val range: DateRangeSelection = DateRangeSelection(),
    /** Null = [defaultSort] of the tab. */
    val sort: DateSort? = null,
) {
    val activeCount: Int get() =
        (if (query.isNotBlank()) 1 else 0) + (if (childProfileId != null) 1 else 0) + (if (simulatedOnly) 1 else 0) +
            (if (range.preset != DatePreset.ALL) 1 else 0)
}

/** The rows of one tab after the client-side filters, date range and sort ([DemoFilters.bookings]). */
fun visibleSchedule(
    items: List<MergedBooking>,
    tab: ScheduleTab,
    filters: ScheduleFilters,
    today: LocalDate,
    nowMillis: Long,
    zone: ZoneId = JAKARTA,
): List<MergedBooking> = DemoFilters.bookings(
    items.filter { scheduleTab(it.booking, nowMillis) == tab },
    BookingFilter(
        query = filters.query.takeIf { it.isNotBlank() },
        childProfileId = filters.childProfileId,
        simulated = if (filters.simulatedOnly) true else null,
        range = bookingRange(filters.range, tab, today),
        sort = filters.sort ?: defaultSort(tab),
    ),
    zone,
)

/** Empty-state title per tab. */
fun scheduleEmptyTitle(tab: ScheduleTab, filtered: Boolean): UiText = UiText.res(
    when {
        filtered -> R.string.schedule_empty_filtered
        tab == ScheduleTab.UPCOMING -> R.string.schedule_empty_upcoming
        tab == ScheduleTab.DONE -> R.string.schedule_empty_done
        else -> R.string.schedule_empty_cancelled
    },
)

val CHANGE_RULE_TEXT: UiText = UiText.res(R.string.change_rule)
val SIM_BOOKING_NOTE: UiText = UiText.res(R.string.sim_booking_note)
val SIM_CHANGE_NOTE: UiText = UiText.res(R.string.sim_change_note)

/** Cancel (UX hint; the backend enforces the rule): PENDING_PAYMENT any time, otherwise >= 24 h before. */
fun canCancelBooking(b: Booking, nowMillis: Long): Boolean = DemoBookingRules.canCancel(b.status, b.startAt, nowMillis)

/** Reschedule (UX hint): WAITING_CONFIRMATION / CONFIRMED at least 24 h before the current start. */
fun canRescheduleBooking(b: Booking, nowMillis: Long): Boolean {
    if (b.status != "WAITING_CONFIRMATION" && b.status != "CONFIRMED") return false
    val start = parseInstant(b.startAt) ?: return false
    return start.toEpochMilli() - nowMillis >= DemoBookingRules.MIN_NOTICE_MILLIS
}

/** Explanation line of an expanded row (most specific first); null when there is nothing to add. */
fun bookingNote(m: MergedBooking): UiText? {
    val b = m.booking
    return when {
        m.isSimulated -> SIM_BOOKING_NOTE
        m.hasSimulatedChange -> SIM_CHANGE_NOTE
        b.status in setOf("CANCELLED", "REJECTED") && !b.cancelReason.isNullOrBlank() -> UiText.res(R.string.booking_note_reason, b.cancelReason)
        b.status == "WAITING_CONFIRMATION" -> UiText.res(R.string.booking_note_waiting)
        b.status == "PENDING_PAYMENT" -> UiText.res(R.string.booking_note_pending_payment)
        b.status == "CONFIRMED" -> UiText.res(R.string.booking_note_confirmed)
        else -> null
    }
}

/** "Dipindah dari Sel 1 Des, 10:00" for a (simulated) reschedule. */
fun rescheduledFromText(previousStart: String?, zone: ZoneId = JAKARTA): UiText? =
    nextSlotText(previousStart, zone)?.let { UiText.res(R.string.rescheduled_from, it) }

/** Maps a submit error code to the confirmation screen behaviour. */
fun isSlotConflict(code: String?): Boolean = code == "SLOT_UNAVAILABLE"

val SLOT_CONFLICT_TEXT: UiText = UiText.res(R.string.slot_conflict)

// ---------------------------------------------------------------- booking calendar (TT-032)

/** `GET /teachers/{id}/slots` accepts `days` 1..14, so the booking month is loaded in chunks of this size. */
const val SLOT_CHUNK_DAYS = 14

/**
 * Last bookable date (inclusive): today (WIB) + 1 calendar month, capped at the month end (31 Jan -> 28/29 Feb),
 * the backend's `BOOKING_TOO_FAR` limit. `plusMonths` caps the same way.
 */
fun bookingLimit(today: LocalDate): LocalDate = today.plusMonths(1)

/** Every date that can be booked: today through [bookingLimit], inclusive. */
fun bookingDays(today: LocalDate): List<LocalDate> {
    val last = bookingLimit(today)
    return generateSequence(today) { it.plusDays(1) }.takeWhile { !it.isAfter(last) }.toList()
}

/** One slots request: `from` and `days` (1..[SLOT_CHUNK_DAYS]). */
data class SlotChunk(val from: LocalDate, val days: Int)

/** Consecutive slot requests that together cover [days] (a month needs 3 requests). */
fun slotChunks(days: List<LocalDate>, size: Int = SLOT_CHUNK_DAYS): List<SlotChunk> =
    days.chunked(size).map { SlotChunk(it.first(), it.size) }

/** Slots of all chunks as one list: duplicates removed, ordered by start. */
fun mergeSlots(chunks: List<List<Slot>>): List<Slot> =
    chunks.flatten().distinctBy { it.startAt }.sortedBy { parseInstant(it.startAt) ?: Instant.MAX }

/** Months the calendar can show (the month navigation stays inside them). */
fun bookingMonths(days: List<LocalDate>): List<YearMonth> = days.map(YearMonth::from).distinct()

/** What one calendar cell shows. */
enum class PickDayState {
    /** Before today or after the limit: not part of the booking range. */
    OUT_OF_RANGE,
    /** In range, no free time. */
    NONE,
    /** In range, only the parent's own booking ("Jadwal Anda"). */
    MINE_ONLY,
    /** In range with at least one free time: marked and selectable. */
    FREE,
}

fun pickDayState(day: SlotDay?): PickDayState = when {
    day == null -> PickDayState.OUT_OF_RANGE
    day.selectable -> PickDayState.FREE
    day.options.any { it.mine } -> PickDayState.MINE_ONLY
    else -> PickDayState.NONE
}

/** TalkBack label of a calendar cell: the date and its availability. */
fun pickDayA11y(date: LocalDate, day: SlotDay?): UiText =
    day?.let { slotDayA11y(it) } ?: UiText.res(R.string.slot_day_out_of_range_a11y, fullDayTitle(date))

/** True for the backend's 422 when `start_at` is past the booking limit. */
fun isBookingTooFar(code: String?): Boolean = code == "BOOKING_TOO_FAR"

/** "Jadwal hanya bisa dipesan paling lambat Selasa, 29 Desember 2026…" from `details.max_date` (YYYY-MM-DD). */
fun bookingTooFarText(maxDate: String?): UiText =
    maxDate?.let { runCatching { LocalDate.parse(it.trim()) }.getOrNull() }
        ?.let { UiText.res(R.string.booking_too_far, fullDayYear(it)) }
        ?: UiText.res(R.string.booking_too_far_generic)
