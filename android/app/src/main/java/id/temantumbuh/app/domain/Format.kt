package id.temantumbuh.app.domain

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

val JAKARTA: ZoneId = ZoneId.of("Asia/Jakarta")
private val ID_LOCALE = Locale("id", "ID")

/** 25000 -> "Rp 25.000" (integer IDR from the server). */
fun formatRupiah(amount: Long): String {
    val digits = kotlin.math.abs(amount).toString().reversed().chunked(3).joinToString(".").reversed()
    return (if (amount < 0) "-Rp " else "Rp ") + digits
}

fun parseInstant(value: String?): Instant? = value?.let { runCatching { Instant.parse(it) }.getOrNull() }

private val dateTimeFmt = DateTimeFormatter.ofPattern("EEE, d MMM yyyy · HH:mm", ID_LOCALE)
private val dateFmt = DateTimeFormatter.ofPattern("d MMM yyyy", ID_LOCALE)
private val timeFmt = DateTimeFormatter.ofPattern("HH:mm", ID_LOCALE)
private val dayFmt = DateTimeFormatter.ofPattern("EEE d", ID_LOCALE)

fun formatDateTime(value: String?): String = parseInstant(value)?.atZone(JAKARTA)?.format(dateTimeFmt)?.plus(" WIB") ?: "-"
fun formatDate(value: String?): String = parseInstant(value)?.atZone(JAKARTA)?.format(dateFmt) ?: "-"
fun formatTime(value: String?): String = parseInstant(value)?.atZone(JAKARTA)?.format(timeFmt) ?: "-"
fun formatDay(date: java.time.LocalDate): String = date.format(dayFmt)

fun formatDuration(seconds: Long?): String {
    val s = seconds ?: return "-"
    val m = s / 60
    return if (m > 0) "$m menit ${s % 60} detik" else "$s detik"
}
