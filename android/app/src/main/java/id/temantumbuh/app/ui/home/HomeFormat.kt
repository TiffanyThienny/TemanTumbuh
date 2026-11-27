package id.temantumbuh.app.ui.home

import id.temantumbuh.app.domain.JAKARTA
import id.temantumbuh.app.domain.model.LearningSession
import id.temantumbuh.app.domain.parseInstant
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

// Presentation-only helpers for Beranda (TT-023). Pure functions, unit-tested in HomeRedesignTT023Test.
// Everything here formats data the server returned; nothing invents progress or activity.

private val ID = Locale("id", "ID")
private val headerDateFmt = DateTimeFormatter.ofPattern("EEEE, d MMMM", ID)
private val clockFmt = DateTimeFormatter.ofPattern("HH.mm", ID)
private val shortDayFmt = DateTimeFormatter.ofPattern("EEE, d MMM", ID)

/** One learning category on Beranda; the code is the learning route argument. */
data class HomeCategory(val code: String, val label: String, val hint: String)

/** The four in-app learning categories (free content, never gated by Marketplace purchases). */
val HOME_CATEGORIES = listOf(
    HomeCategory("NUMBER", "Angka", "Hitung benda bersama"),
    HomeCategory("LETTER", "Huruf", "Kenali bentuk dan bunyi"),
    HomeCategory("VOCABULARY", "Kosakata", "Kata baru sehari-hari"),
    HomeCategory("OBJECT", "Benda", "Benda di sekitar rumah"),
)

/** Greeting by local hour: pagi 04–10, siang 11–14, sore 15–17, malam otherwise. */
fun timeGreeting(hour: Int): String = when (hour) {
    in 4..10 -> "Selamat pagi"
    in 11..14 -> "Selamat siang"
    in 15..17 -> "Selamat sore"
    else -> "Selamat malam"
}

/** "Selasa, 25 November" (today's date on the device, Jakarta time). */
fun homeDateLine(date: LocalDate): String = date.format(headerDateFmt)

/**
 * When a session started, relative to [now]: "Hari ini, 19.20", "Kemarin, 08.10", otherwise
 * "Sen, 23 Nov, 19.20". Null when the timestamp cannot be parsed (the caller then omits the time).
 */
fun relativeSessionTime(startedAt: String?, now: ZonedDateTime): String? {
    val at = parseInstant(startedAt)?.atZone(JAKARTA) ?: return null
    val days = ChronoUnit.DAYS.between(at.toLocalDate(), now.withZoneSameInstant(JAKARTA).toLocalDate())
    val clock = at.format(clockFmt)
    return when (days) {
        0L -> "Hari ini, $clock"
        1L -> "Kemarin, $clock"
        else -> "${at.format(shortDayFmt)}, $clock"
    }
}

/** Short duration for meta lines: "<1 mnt", "8 mnt", "1 jam 5 mnt"; null when the server sent none. */
fun shortDuration(seconds: Long?): String? {
    val s = seconds ?: return null
    if (s < 60) return "<1 mnt"
    val m = s / 60
    return if (m < 60) "$m mnt" else "${m / 60} jam" + (if (m % 60 > 0) " ${m % 60} mnt" else "")
}

/** Category names of a session ("Angka, Huruf"), or "Sesi belajar" when the server sent none. */
fun sessionTitle(session: LearningSession, label: (String) -> String = ::homeCategoryLabel): String =
    session.categoryCodes.joinToString { label(it) }.ifBlank { "Sesi belajar" }

/** Meta line of a compact session row: time, completed activities and duration, each only when known. */
fun sessionMeta(session: LearningSession, now: ZonedDateTime): String = listOfNotNull(
    relativeSessionTime(session.startedAt, now),
    "${session.activitiesCompleted} aktivitas selesai",
    shortDuration(session.durationSeconds),
).joinToString(" · ")

/**
 * Real progress of one session: completed out of attempted activities, only when something was
 * attempted. Never extrapolated to the whole category (the API does not report a category total).
 */
data class SessionProgress(val completed: Int, val attempted: Int) {
    val fraction: Float get() = if (attempted <= 0) 0f else (completed.toFloat() / attempted).coerceIn(0f, 1f)
    val text: String get() = "$completed dari $attempted aktivitas tuntas"
}

fun sessionProgress(session: LearningSession): SessionProgress? =
    if (session.activitiesAttempted <= 0) null
    else SessionProgress(session.activitiesCompleted.coerceIn(0, session.activitiesAttempted), session.activitiesAttempted)

private val HOME_CODES = HOME_CATEGORIES.map { it.code }.toSet()

/** Category label for Home rows; the deprecated gesture simulation gets a readable name instead of its code. */
fun homeCategoryLabel(code: String): String =
    HOME_CATEGORIES.firstOrNull { it.code == code }?.label ?: if (code == "GESTURE") "Gerakan Jari (simulasi)" else code

/**
 * The newest session (sessions arrive newest first, api.md) whose first category is one of the four
 * learning categories, so "Lanjutkan" always opens a real learning route. Null when there is none.
 */
fun heroSession(sessions: List<LearningSession>): LearningSession? =
    sessions.firstOrNull { it.categoryCodes.firstOrNull() in HOME_CODES }

/** Sessions for the "Sesi sebelumnya" list: the hero session is already shown above, so it is skipped. */
fun previousSessions(sessions: List<LearningSession>, hero: LearningSession?, max: Int = 3): List<LearningSession> =
    sessions.filter { it.id != hero?.id }.take(max)
