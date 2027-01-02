package uk.co.ekult.around

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

// How dates, times, lengths and numbers are written, on all pages and in notifications.

private val WHEN = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", Locale.ENGLISH)
private val DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
private val SHORT_DAY = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
private val SECONDS = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ENGLISH)

fun localAt(at: Long, zone: ZoneId = ZoneId.systemDefault()): ZonedDateTime = Instant.ofEpochMilli(at).atZone(zone)
fun dayAt(at: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate = localAt(at, zone).toLocalDate()

/** "Sat 2 Jan, 14:05" */
fun whenText(at: Long): String = localAt(at).format(WHEN)
/** "Sat 2 Jan" */
fun dayText(day: LocalDate): String = day.format(DAY)
fun dayText(at: Long): String = dayText(dayAt(at))
/** "2 Jan" */
fun shortDayText(at: Long): String = localAt(at).format(SHORT_DAY)
/** "14:05" */
fun clockText(at: Long): String = localAt(at).format(CLOCK)
/** "14:05:30" */
fun secondsText(at: Long): String = localAt(at).format(SECONDS)

/** "40 s", "75 min" */
fun span(ms: Long): String {
    val seconds = (ms / 1000).coerceAtLeast(0)
    return if (seconds < 60) "$seconds s" else "${seconds / 60} min"
}

/** The same with hours: "1 h 15 min". */
fun longSpan(ms: Long) = if (ms < 3_600_000) span(ms) else "${ms / 3_600_000} h ${ms / 60_000 % 60} min"

fun hoursText(minutes: Long) = if (minutes < 120) "$minutes minutes" else "%.1f hours".format(Locale.UK, minutes / 60.0)

/** "1 scan", "2 scans" */
fun countOf(count: Int, one: String, many: String = one + "s") = if (count == 1) "1 $one" else "$count $many"

/** "12,345" */
fun countText(count: Int): String = "%,d".format(Locale.UK, count)

fun metresText(metres: Int) = if (metres < 1000) "$metres m" else "%.1f km".format(Locale.UK, metres / 1000.0)
