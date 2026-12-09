package id.temantumbuh.app.ui.home

import id.temantumbuh.app.domain.JAKARTA
import id.temantumbuh.app.domain.model.LearningSession
import id.temantumbuh.app.domain.parseInstant
import id.temantumbuh.app.data.demo.LearningHistoryEntry
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import androidx.annotation.StringRes
import id.temantumbuh.app.domain.AppLocale
import id.temantumbuh.app.ui.marketplace.joinTexts
import id.temantumbuh.app.R
import id.temantumbuh.app.ui.common.UiText

// Presentation-only helpers for Beranda (TT-023). Pure functions, unit-tested in HomeRedesignTT023Test.
// Everything here formats data the server returned; nothing invents progress or activity.

// Day and month names follow the app language (AppLocale, TT-030 A2).
private fun fmt(pattern: String) = DateTimeFormatter.ofPattern(pattern, AppLocale.locale)
private val headerDateFmt get() = fmt("EEEE, d MMMM")
private val clockFmt get() = fmt("HH.mm")
private val shortDayFmt get() = fmt("EEE, d MMM")

/** One learning category on Beranda; the code is the learning route argument. Labels are string resources. */
data class HomeCategory(val code: String, @StringRes val label: Int, @StringRes val hint: Int)

/** The four in-app learning categories (free content, never gated by Marketplace purchases). */
val HOME_CATEGORIES = listOf(
    HomeCategory("NUMBER", R.string.category_number, R.string.home_hint_number),
    HomeCategory("LETTER", R.string.category_letter, R.string.home_hint_letter),
    HomeCategory("VOCABULARY", R.string.category_vocabulary, R.string.home_hint_vocabulary),
    HomeCategory("OBJECT", R.string.category_object, R.string.home_hint_object),
)

/** Greeting by local hour: pagi 04–10, siang 11–14, sore 15–17, malam otherwise. */
fun timeGreeting(hour: Int): UiText = UiText.res(
    when (hour) {
        in 4..10 -> R.string.greeting_morning
        in 11..14 -> R.string.greeting_noon
        in 15..17 -> R.string.greeting_afternoon
        else -> R.string.greeting_night
    },
)

/** "Selasa, 25 November" (today's date on the device, Jakarta time). */
fun homeDateLine(date: LocalDate): String = date.format(headerDateFmt)

/**
 * When a session started, relative to [now]: "Hari ini, 19.20", "Kemarin, 08.10", otherwise
 * "Sen, 23 Nov, 19.20". Null when the timestamp cannot be parsed (the caller then omits the time).
 */
fun relativeSessionTime(startedAt: String?, now: ZonedDateTime): UiText? {
    val at = parseInstant(startedAt)?.atZone(JAKARTA) ?: return null
    val days = ChronoUnit.DAYS.between(at.toLocalDate(), now.withZoneSameInstant(JAKARTA).toLocalDate())
    val clock = at.format(clockFmt)
    return when (days) {
        0L -> UiText.res(R.string.time_today, clock)
        1L -> UiText.res(R.string.time_yesterday, clock)
        else -> UiText.res(R.string.time_other_day, at.format(shortDayFmt), clock)
    }
}

/** Short duration for meta lines: "<1 mnt", "8 mnt", "1 jam 5 mnt"; null when the server sent none. */
fun shortDuration(seconds: Long?): UiText? {
    val s = seconds ?: return null
    if (s < 60) return UiText.res(R.string.duration_under_min)
    val m = (s / 60).toInt()
    return when {
        m < 60 -> UiText.res(R.string.duration_min, m)
        m % 60 > 0 -> UiText.res(R.string.duration_hour_min, m / 60, m % 60)
        else -> UiText.res(R.string.duration_hour, m / 60)
    }
}

/** Category names of a session ("Angka, Huruf"), or "Sesi belajar" when the server sent none. */
fun sessionTitle(session: LearningSession, label: (String) -> UiText = ::homeCategoryLabel): UiText =
    session.categoryCodes.map(label).reduceOrNull { a, b -> UiText.Res(R.string.list_join, listOf(a, b)) }
        ?: UiText.res(R.string.learning_session)

/** Meta line of a compact session row: time, completed activities and duration, each only when known. */
fun sessionMeta(session: LearningSession, now: ZonedDateTime): UiText = joinTexts(
    listOfNotNull(
        relativeSessionTime(session.startedAt, now),
        UiText.plural(R.plurals.activities_completed, session.activitiesCompleted, session.activitiesCompleted),
        shortDuration(session.durationSeconds),
    ),
)

/**
 * Real progress of one session: completed out of attempted activities, only when something was
 * attempted. Never extrapolated to the whole category (the API does not report a category total).
 */
data class SessionProgress(val completed: Int, val attempted: Int) {
    val fraction: Float get() = if (attempted <= 0) 0f else (completed.toFloat() / attempted).coerceIn(0f, 1f)
    val text: UiText get() = UiText.res(R.string.session_progress, completed, attempted)
}

fun sessionProgress(session: LearningSession): SessionProgress? =
    if (session.activitiesAttempted <= 0) null
    else SessionProgress(session.activitiesCompleted.coerceIn(0, session.activitiesAttempted), session.activitiesAttempted)

private val HOME_CODES = HOME_CATEGORIES.map { it.code }.toSet()

/** Category label for Home rows; the deprecated gesture simulation gets a readable name instead of its code. */
fun homeCategoryLabel(code: String): UiText =
    HOME_CATEGORIES.firstOrNull { it.code == code }?.let { UiText.res(it.label) }
        ?: if (code == "GESTURE") UiText.res(R.string.gesture_category) else UiText.raw(code)

/**
 * The newest session (sessions arrive newest first, api.md) whose first category is one of the four
 * learning categories, so "Lanjutkan" always opens a real learning route. Null when there is none.
 */
fun heroSession(sessions: List<LearningSession>): LearningSession? =
    sessions.firstOrNull { it.categoryCodes.firstOrNull() in HOME_CODES }

/** Sessions for the "Sesi sebelumnya" list: the hero session is already shown above, so it is skipped. */
fun previousSessions(sessions: List<LearningSession>, hero: LearningSession?, max: Int = 3): List<LearningSession> =
    sessions.filter { it.id != hero?.id }.take(max)

/** Small progress line of the compact "Lanjutkan belajar" card: "0/2 tuntas" (TT-034). */
fun homeProgressText(done: Int, total: Int): UiText = UiText.res(R.string.home_progress_short, done.coerceIn(0, total), total)

/** "Pak Bayu · 11:15–12:00 WIB" for the Home schedule card (TT-034); the teacher is omitted when unknown. */
fun homeBookingMeta(teacher: String?, startAt: String?, endAt: String?): UiText {
    val time = UiText.res(R.string.time_wib, "${formatTimeOrDash(startAt)}–${formatTimeOrDash(endAt)}")
    val name = teacher?.trim()?.takeIf { it.isNotEmpty() } ?: return time
    return UiText.res(R.string.home_booking_meta, name, time)
}

private fun formatTimeOrDash(value: String?): String = id.temantumbuh.app.domain.formatTime(value)

/**
 * Week tracker on Beranda (TT-045): for the Monday-to-Sunday week that contains [today], whether at least one
 * learning history entry (server session or local mark) falls on each day in [zone]. Real history only; an
 * unparseable timestamp is ignored (pure).
 */
fun weekLearningDays(history: List<LearningHistoryEntry>, today: LocalDate, zone: java.time.ZoneId = JAKARTA): List<Boolean> {
    val monday = today.minusDays((today.dayOfWeek.value - 1).toLong())
    val days = history.mapNotNull { e -> parseInstant(e.at)?.atZone(zone)?.toLocalDate() }.toSet()
    return (0 until 7).map { monday.plusDays(it.toLong()) in days }
}

/** Index (0 = Monday) of [today] in its week (pure). */
fun weekdayIndex(today: LocalDate): Int = today.dayOfWeek.value - 1

/** Short day names Monday first, in the app language ("Sen", "Sel", … / "Mon", "Tue", …) (pure). */
fun shortWeekdayNames(): List<String> =
    java.time.DayOfWeek.values().map { it.getDisplayName(java.time.format.TextStyle.SHORT, AppLocale.locale).take(3) }
