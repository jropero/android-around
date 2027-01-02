package uk.co.ekult.around

import android.content.Context
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// What the networks told in all scans: devices connected, how full the channel was, and when.

/** An access point in one hour of one day. Each scan counts once, also a long one. [told]: scans in which it told its load. */
@Serializable
data class HourSum(
    @SerialName("n") val scans: Int = 0, @SerialName("l") val levels: Int = 0, @SerialName("t") val told: Int = 0,
    @SerialName("d") val devices: Double = 0.0, @SerialName("D") val mostDevices: Int = 0,
    @SerialName("b") val busy: Double = 0.0, @SerialName("B") val mostBusy: Int = 0,
) {
    operator fun plus(o: HourSum) = HourSum(
        scans + o.scans, levels + o.levels, told + o.told, devices + o.devices, maxOf(mostDevices, o.mostDevices), busy + o.busy, maxOf(mostBusy, o.mostBusy),
    )

    val meanDevices get() = if (told == 0) null else devices / told
    /** Percent. */
    val meanBusy get() = if (told == 0) null else busy / told
}

fun Iterable<HourSum>.total(): HourSum = fold(HourSum(), HourSum::plus)

/** [channels]: scans on each frequency. [days]: by date, then by hour. */
@Serializable
data class PastPoint(@SerialName("s") val name: String, @SerialName("c") val channels: Map<Int, Int>, @SerialName("h") val days: Map<String, Map<Int, HourSum>>) {
    val total by lazy { days.values.flatMap { it.values }.total() }
    val frequency get() = channels.maxBy { it.value }.key
    val band get() = Point("", "", 0, frequency, null, "").band
    fun hour(hour: Int): HourSum = days.values.mapNotNull { it[hour] }.total()
}

/** [hours]: how many scans there were, by date, in each hour. [own]: scans in which the phone was connected to a name. */
@Serializable
data class PastBook(
    val shortUpTo: Long = 0, val longUpTo: Long = 0, val rules: Int = 0, val points: Map<String, PastPoint> = emptyMap(),
    val hours: Map<String, List<Int>> = emptyMap(), val own: Map<String, Int> = emptyMap(),
    /** How far the files of [OpenTape] are read: each counts as one scan. */ val openUpTo: Long = 0,
) {
    val scans get() = hours.values.sumOf { it.sum() }

    fun with(some: List<PastScan>, zone: ZoneId = ZoneId.systemDefault()): PastBook {
        val points = HashMap(points)
        val hours = HashMap(hours)
        val own = HashMap(own)
        for (scan in some) {
            val time = localAt(scan.at, zone)
            val day = time.toLocalDate().toString()
            val hour = time.hour
            hours[day] = (hours[day] ?: List(24) { 0 }).mapIndexed { i, n -> if (i == hour) n + 1 else n }
            scan.own.forEach { own.merge(it, 1, Int::plus) }
            for ((bssid, one) in scan.points) {
                val old = points[bssid] ?: PastPoint(one.name, emptyMap(), emptyMap())
                val today = old.days[day].orEmpty()
                points[bssid] = PastPoint(
                    one.name, old.channels + (one.frequency to (old.channels[one.frequency] ?: 0) + 1),
                    old.days + (day to today + (hour to (today[hour] ?: HourSum()) + one.sum)),
                )
            }
        }
        return copy(points = points, hours = hours, own = own)
    }
}

class PastHeard(val name: String, val frequency: Int, val sum: HourSum)
class PastScan(val at: Long, val points: Map<String, PastHeard>, val own: Set<String>)

/** From the raw log of a scan. Those without a name are left out: nothing would tell them apart on a page. */
fun pastOf(at: Long, lines: Sequence<String>): PastScan {
    val about = HashMap<String, List<String>>()
    val levels = HashMap<String, Int>()
    val loads = HashMap<String, ArrayList<Load>>()
    val own = HashSet<String>()
    for (line in lines) {
        if (line.length < 2 || line[1] != '\t' || line[0] !in "Wwlo") continue
        val p = line.split('\t', limit = 7)
        when (line[0]) {
            'W' -> if (p.size > 4) about[p[1]] = p
            'w' -> about[p.getOrNull(2)]?.let { one -> p.getOrNull(3)?.toIntOrNull()?.let { levels.merge(one[2], it, ::maxOf) } }
            'l' -> if (p.size > 3 && p[3].length >= 6) runCatching { p[3].take(6).unhex() }.getOrNull()?.let { loads.getOrPut(p[2]) { ArrayList() } += loadOf(it) }
            'o' -> p.getOrNull(3)?.trim('\u0000', ' ')?.ifEmpty { null }?.let { own += it }
        }
    }
    val points = about.values.associateBy { it[2] }.mapNotNull { (bssid, one) ->
        val name = one[3].trim('\u0000', ' ').ifEmpty { return@mapNotNull null }
        val frequency = one[4].toIntOrNull() ?: return@mapNotNull null
        val level = levels[bssid] ?: return@mapNotNull null
        val load = loads[bssid].orEmpty()
        val sum = if (load.isEmpty()) HourSum(1, level) else HourSum(
            1, level, 1, load.map { it.devices }.average().short(), load.maxOf { it.devices }, load.map { it.busy }.average().short(), load.maxOf { it.busy },
        )
        bssid to PastHeard(name, frequency, sum)
    }.toMap()
    return PastScan(at, points, own)
}

/** One digit is enough, and the file stays small. */
private fun Double.short() = (this * 10).roundToInt() / 10.0

private val BAND_IN_NAME = Regex("[-_ .]*(2[.,]?4?|5|6) ?ghz", RegexOption.IGNORE_CASE)

/** What the names of one network have in common: "Home 5 GHz", "Home_EXT" and "Home" are one. Two owners can have the same. */
fun familyOf(name: String): String = BAND_IN_NAME.replace(stemOf(name), "").ifEmpty { name }.lowercase()

/** All access points whose names belong together. */
class PastNetwork(val family: String, points: Map<String, PastPoint>, /** The phone uses it. */ val own: Boolean) {
    /** The most heard first. */
    val points = points.toList().sortedByDescending { it.second.total.scans }
    val names = this.points.map { it.second.name }.distinct().let { all -> all.sortedBy { it.length } }
    val name get() = names.first()
    /** One with many is in many places, each with devices of its own: they cannot be added up. */
    val isOne get() = points.size <= MOST_OF_ONE
    val told = this.points.filter { it.second.total.told >= TOLD_ENOUGH }
    /** Connected on average: of all its access points together, or of each if there are many. */
    val devices: Double? = told.mapNotNull { it.second.total.meanDevices }.let { if (it.isEmpty()) null else if (isOne) it.sum() else it.average() }
    /** Of its fullest channel, in percent. */
    val busy: Double? = told.mapNotNull { it.second.total.meanBusy }.maxOrNull()
    /** The parts whose devices are added up: each access point, or all of many as if they were one. */
    val parts: List<Pair<String, List<PastPoint>>> = if (isOne) told.map { (_, point) -> labelOf(point) to listOf(point) } else listOf("each" to told.map { it.second })

    /** As short as it can be told apart from the others. */
    fun labelOf(point: PastPoint): String = when {
        told.count { it.second.band == point.band } == 1 -> point.band
        isRepeater(point.name) -> "repeater ${point.band}"
        told.count { it.second.band == point.band && it.second.name == point.name } == 1 -> if (told.count { it.second.band == point.band && !isRepeater(it.second.name) } == 1) point.band else "${point.name}, ${point.band}"
        else -> "${point.name}, ${point.band}, channel ${channelOf(point.frequency)}"
    }

    /** Devices of each part in an hour, of one day or of all; null for a part that did not tell it then. */
    fun devicesAt(hour: Int, day: String? = null): List<Double?> = parts.map { (_, points) ->
        points.mapNotNull { if (day == null) it.hour(hour) else it.days[day]?.get(hour) }.total().meanDevices
    }

    /** In how many scans at least. */
    val scans = this.points.first().second.total.scans

    companion object {
        const val MOST_OF_ONE = 6
        const val TOLD_ENOUGH = 3
    }
}

/** Heard less often, they were only passed by. */
const val PAST_ENOUGH = 10

fun PastBook.networks(): List<PastNetwork> {
    val mine = own.maxByOrNull { it.value }?.key?.let(::familyOf)
    return points.entries.groupBy { familyOf(it.value.name) }.map { (family, some) -> PastNetwork(family, some.associate { it.key to it.value }, family == mine) }.sortedByDescending { it.scans }
}

/** The last [most] days until the newest, also those without a scan. */
fun PastBook.lastDays(most: Int): List<LocalDate> {
    val all = hours.keys.map(LocalDate::parse).ifEmpty { return emptyList() }
    return generateSequence(all.max()) { it.minusDays(1) }.take(most).takeWhile { it >= all.min() }.toList()
}

/** Raise it after changing what is read: all scans are then read again. */
private const val READ = 1

/** files/wifi.json has names and addresses, and can be made again from the scans. */
object WifiPast {
    private val file = jsonFile<PastBook>("wifi")
    private val state = MutableStateFlow(PastBook())
    val book: StateFlow<PastBook> = state
    private val left = MutableStateFlow(0)
    val reading: StateFlow<Int> = left
    private var loaded = false
    private val filling = Mutex()

    suspend fun fill(context: Context, kept: List<Kept>, snaps: List<Snap>) = filling.withLock {
        if (!loaded) {
            file.read(context)?.takeIf { it.rules == READ }?.let { state.value = it }
            loaded = true
        }
        val old = state.value
        // A long one is read once, when it is surely over.
        val over = System.currentTimeMillis() - LISTEN_MS - 2 * 60_000
        val new = (snaps.filter { it.at > old.shortUpTo && it.at != Scanner.tapeAt }.map { it.at to true } + kept.filter { it.at > old.longUpTo && it.at < over }.map { it.at to false }).sortedBy { it.first }
        OpenTape.starts(context, old.openUpTo).chunked(60).forEach { some ->
            // While nothing was heard, it was no scan.
            val read = some.mapNotNull { at -> OpenTape.logText(context, at)?.let { pastOf(at, it.lineSequence()) } }.filter { it.points.isNotEmpty() }
            val book = state.value.with(read).copy(rules = READ, openUpTo = some.last())
            file.write(context, book)
            state.value = book
        }
        if (new.isEmpty()) return@withLock
        left.value = new.size
        try {
            new.chunked(60).forEach { some ->
                val read = some.mapNotNull { (at, short) ->
                    left.value--
                    (if (short) History.logText(context, at) else Recordings.logText(context, at))?.let { pastOf(at, it.lineSequence()) }
                }
                val book = state.value.with(read).copy(
                    rules = READ, shortUpTo = some.lastOrNull { it.second }?.first ?: state.value.shortUpTo, longUpTo = some.lastOrNull { !it.second }?.first ?: state.value.longUpTo,
                )
                file.write(context, book)
                state.value = book
            }
        } finally {
            left.value = 0
        }
    }
}
