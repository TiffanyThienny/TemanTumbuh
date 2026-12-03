package id.temantumbuh.app.domain

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

val JAKARTA: ZoneId = ZoneId.of("Asia/Jakarta")

/** 25000 -> "Rp 25.000" (integer IDR from the server); grouping follows the app language ("Rp 25,000" in English). */
fun formatRupiah(amount: Long): String {
    val sep = if (AppLocale.language == "en") "," else "."
    val digits = kotlin.math.abs(amount).toString().reversed().chunked(3).joinToString(sep).reversed()
    return (if (amount < 0) "-Rp " else "Rp ") + digits
}

fun parseInstant(value: String?): Instant? = value?.let { runCatching { Instant.parse(it) }.getOrNull() }

// Month and day names follow the app language (TT-030 A2); the clock stays Jakarta time ("WIB").
private fun fmt(pattern: String): DateTimeFormatter = DateTimeFormatter.ofPattern(pattern, AppLocale.locale)
private val dateTimeFmt get() = fmt("EEE, d MMM yyyy · HH:mm")
private val dateFmt get() = fmt("d MMM yyyy")
private val timeFmt get() = fmt("HH:mm")
private val dayFmt get() = fmt("EEE d")

fun formatDateTime(value: String?): String = parseInstant(value)?.atZone(JAKARTA)?.format(dateTimeFmt)?.plus(" WIB") ?: "-"
fun formatDate(value: String?): String = parseInstant(value)?.atZone(JAKARTA)?.format(dateFmt) ?: "-"
fun formatTime(value: String?): String = parseInstant(value)?.atZone(JAKARTA)?.format(timeFmt) ?: "-"
fun formatDay(date: java.time.LocalDate): String = date.format(dayFmt)

