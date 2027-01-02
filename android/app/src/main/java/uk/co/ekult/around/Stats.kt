package uk.co.ekult.around

import java.time.DayOfWeek
import java.time.LocalDate
import kotlinx.serialization.Serializable

/** What was heard, only counted: no names, no addresses, no places. Of one scan, or of many added up. */
@Serializable
class Tally(
    val addresses: Int = 0, val boxes: Int = 0,
    /** Say a name; do not, but can be recognised. */
    val named: Int = 0, val fixed: Int = 0,
    /** By the name of a [Kind]. */
    val kinds: Map<String, Int> = emptyMap(), val makers: Map<String, Int> = emptyMap(),
    /** Boxes by the name of a [Guard], a [Traffic], their newest Wi-Fi and their maker; access points by band. */
    val guards: Map<String, Int> = emptyMap(), val traffic: Map<String, Int> = emptyMap(), val waves: Map<String, Int> = emptyMap(),
    val boxMakers: Map<String, Int> = emptyMap(), val bands: Map<String, Int> = emptyMap(),
    val connected: Int = 0,
    /** Not in [makers]: often only one more address of a device that is counted already, see [Meaning.second]. */
    val second: Int = 0,
) {
    operator fun plus(o: Tally) = Tally(
        addresses + o.addresses, boxes + o.boxes, named + o.named, fixed + o.fixed, kinds and o.kinds, makers and o.makers,
        guards and o.guards, traffic and o.traffic, waves and o.waves, boxMakers and o.boxMakers, bands and o.bands, connected + o.connected,
        second + o.second,
    )
}

/** Added up key by key. */
infix fun Map<String, Int>.and(o: Map<String, Int>) = (keys + o.keys).associateWith { (this[it] ?: 0) + (o[it] ?: 0) }
private fun <T> Iterable<T>.counted(what: (T) -> String?) = mapNotNull(what).groupingBy { it }.eachCount()

/** [card]: who made the radio of an address. */
fun tallyOf(sights: List<Sight>, points: List<Point>, card: (String) -> String?): Tally {
    val boxes = routersOf(points)
    return Tally(
        sights.size, boxes.size, sights.count { it.name != null }, sights.count { it.name == null && it.recognisable },
        sights.counted { it.meaning.kind.name }, sights.filter { !it.meaning.second }.counted { it.meaning.maker },
        boxes.counted { it.guard.name },
        boxes.counted { box -> box.use?.let { Load(0, it).traffic.name } },
        boxes.counted { box -> box.points.mapNotNull { it.generation }.maxOrNull()?.let { "Wi-Fi $it" } ?: "older or unknown" },
        boxes.counted { box -> box.points.firstNotNullOfOrNull { card(it.bssid) } }, points.counted { it.band },
        boxes.sumOf { it.devices ?: 0 }, sights.count { it.meaning.second },
    )
}

/** Short scans of one hour of a day. */
@Serializable
class Hour(val scans: Int = 0, val addresses: Int = 0)

/** A type in the short scans of a day. [at]: the first scan with it, or the first where it was certain. [scans]: in how many.
 * [place]: the first that is known, as only some short scans ask for a position. */
@Serializable
data class DayCatch(val at: Long, val sure: Boolean, val scans: Int, val count: Int, val place: Place? = null)

/** The short scans of a day, added up: one by one they would be too many to keep for good. [ledger]: phone state and sensors.
 * [rules]: as in [Haul], the oldest that any of its [finds] was read with.
 * [sum]: each scan counts again, so its parts are what is there at a time. Counting an address once a day was tried: then what
 * stays counts once, and what changes its address again and again. */
@Serializable
data class DayTally(val day: String, val scans: Int = 0, val sum: Tally = Tally(), val hours: Map<Int, Hour> = emptyMap(), val finds: Map<String, DayCatch> = emptyMap(), val ledger: Ledger = Ledger(), val rules: Int = 1) {
    val date: LocalDate get() = LocalDate.parse(day)
}

/** A short scan, already counted. */
class Short(val at: Long, val tally: Tally, val finds: List<Catch>, val ledger: Ledger = Ledger(), /** Not if it only brings what was found while the app was open: see [shortsIn]. */ val counts: Boolean = true)

fun List<DayTally>.with(short: Short): List<DayTally> {
    val local = localAt(short.at)
    val day = local.toLocalDate().toString()
    val old = find { it.day == day } ?: DayTally(day, rules = RULES)
    val hour = old.hours[local.hour] ?: Hour()
    val finds = short.finds.fold(old.finds) { all, one ->
        val before = all[one.id]
        all + (one.id to when {
            before == null -> DayCatch(short.at, one.sure, 1, one.count, one.place)
            one.sure && !before.sure -> DayCatch(short.at, true, before.scans + 1, one.count, one.place)
            else -> DayCatch(if (one.sure == before.sure) minOf(before.at, short.at) else before.at, before.sure, before.scans + 1, maxOf(before.count, one.count), (before.place?.takeIf { !it.about } ?: one.place.takeIf { one.sure == before.sure }) ?: before.place)
        })
    }
    if (!short.counts) return (filter { it.day != day } + old.copy(finds = finds, ledger = old.ledger + short.ledger)).sortedBy { it.day }
    val new = DayTally(day, old.scans + 1, old.sum + short.tally, old.hours + (local.hour to Hour(hour.scans + 1, hour.addresses + short.tally.addresses)), finds, old.ledger + short.ledger, old.rules)
    return (filter { it.day != day } + new).sortedBy { it.day }
}

/** The same day with its short scans read again by the rules of now. If some of them are gone, what only those had stays, and so do the sums. */
fun DayTally.readAgain(shorts: List<Short>): DayTally {
    val new = shorts.sortedBy { it.at }.fold(emptyList<DayTally>()) { all, one -> all.with(one) }.find { it.day == day }
    if (new == null || shorts.count { it.counts } < scans) return copy(finds = finds + new?.finds.orEmpty(), rules = RULES)
    return new.copy(ledger = ledger, rules = RULES)
}

/** A part of a whole. [key] is what it was counted by. */
data class Part(val key: String, val count: Int, val percent: Double)

/** The largest first. */
fun partsOf(counts: Map<String, Int>, whole: Int = counts.values.sum()): List<Part> =
    counts.filter { it.value > 0 }.map { (key, count) -> Part(key, count, if (whole > 0) 100.0 * count / whole else 0.0) }.sortedWith(compareBy({ -it.count }, { it.key }))

fun percentText(percent: Double) = when {
    percent <= 0 -> "0%"
    percent < 1 -> "under 1%"
    else -> "${Math.round(percent)}%"
}

/** "1 in 3", for those who do not like percent. Null if it is too seldom or too often for that. */
fun oneIn(part: Int, whole: Int): String? = if (part <= 0 || whole <= 0 || part * 2 > whole) null else "1 in ${Math.round(whole.toDouble() / part)}"

/** What the short scans heard on average in each hour; null without a scan. */
fun hoursOf(days: List<DayTally>): List<Double?> = List(24) { hour ->
    val all = days.mapNotNull { it.hours[hour] }
    val scans = all.sumOf { it.scans }
    if (scans == 0) null else all.sumOf { it.addresses }.toDouble() / scans
}

/** The same by day of the week, Monday first. */
fun weekOf(days: List<DayTally>): List<Double?> = DayOfWeek.entries.map { one ->
    val all = days.filter { it.date.dayOfWeek == one }
    val scans = all.sumOf { it.scans }
    if (scans == 0) null else all.sumOf { it.sum.addresses }.toDouble() / scans
}
