package uk.co.ekult.around

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * A cell of the mobile network as the phone hears it at one moment. [id]: empty for a neighbour, which does not tell it. [channel]: tells the frequency.
 * [code]: what also neighbours tell. Not unique in the world, but nearly so in a town. [power]: dBm. [clean]: how far above the noise, dB. [advance]: see [metresOf].
 */
class Cell(
    val serving: Boolean, val id: String, val operator: String, val channel: Int?, val modern: Boolean, val power: Int?,
    val code: String? = null, val clean: Int? = null, val advance: Int? = null, /** RSRQ, dB: see [bustleOf]. */ val quality: Int? = null,
)

private val CELL = Regex("m(?:Nci|Ci|Cid) ?= ?(\\d+)")
private val OPERATOR = Regex("mAlphaLong ?= ?(.*?) mAlphaShort")
private val POWER = Regex("(?:rsrp|ssRsrp|rssi) ?= ?(-\\d+)")
private val RSRP = Regex("(?:rsrp|ssRsrp) ?= ?(-\\d+)")
private val CHANNEL = Regex("m(?:Earfcn|NrArfcn) ?= ?(\\d+)")
private val CODE = Regex("mPci ?= ?(\\d+)")
private val CLEAN = Regex("(?:rssnr|ssSinr) ?= ?(-?\\d+)")
private val QUALITY = Regex("\\brsrq ?= ?(-\\d+)")
private val ADVANCE = Regex(" ta ?= ?(\\d+)")
/** What Android writes when it does not know. */
private val NO_ID = setOf("268435455", "2147483647", "68719476735", "9223372036854775807")

/** From a c line of a raw log: one that serves the phone, or a neighbour. */
fun cellOf(line: String): Cell? {
    if (!line.startsWith("c\t") || "mRegistered=" !in line) return null
    fun find(what: Regex) = what.find(line)?.groupValues?.get(1)
    val power = (find(RSRP) ?: find(POWER)?.takeIf { "CellInfoGsm" in line })?.toIntOrNull()?.takeIf { it in -140..-40 }
    val channel = find(CHANNEL)?.toIntOrNull()
    val modern = "CellInfoNr" in line
    return Cell(
        "mRegistered=YES" in line, find(CELL)?.takeIf { it !in NO_ID }.orEmpty(), find(OPERATOR)?.trim().orEmpty(), channel, modern, power,
        code = find(CODE)?.let { pci -> channel?.let { "$it/$pci" } }, clean = find(CLEAN)?.toIntOrNull()?.takeIf { it in -30..50 },
        // Only of 4G: 5G counts in other steps.
        advance = if (modern) null else find(ADVANCE)?.toIntOrNull()?.takeIf { it in 0..1282 },
        quality = find(QUALITY)?.toIntOrNull()?.takeIf { it in -30..-1 },
    )
}

/** The one that serves the phone; null for a neighbour. */
fun servingOf(line: String): Cell? = if ("mRegistered=YES" !in line) null else cellOf(line)?.takeIf { it.id.isNotEmpty() }

/** The frequency of a 4G channel, in MHz (3GPP 36.101). The bands that Android lists next to it are wrong in many cells: they are not used. */
fun megahertzOf(channel: Int): Int? = when (channel) {
    in 0..599 -> 2100
    in 1200..1949 -> 1800
    in 2750..3449 -> 2600
    in 3450..3799 -> 900
    in 6150..6449 -> 800
    in 9210..9659 -> 700
    in 9920..10359 -> 1500
    else -> null
}

/** One cell in one scan, or in all. [best]: dBm, 0 if never known. [times]: readings, one every 10 s. */
@Serializable
data class Antenna(val id: String, val operator: String, val mhz: Int? = null, val modern: Boolean = false, val best: Int = 0, val times: Int = 0, val first: Long = 0, val place: Place? = null, /** As [Cell.code]. */ val code: String? = null, /** Readings of each [Bustle], empty if none told it. */ val bustle: List<Int> = emptyList()) {
    /** All cells of a 4G mast (or of one site) share this number. For others it is not known how long it is. */
    val mast: Long? get() = if (modern || mhz == null) null else id.toLongOrNull()?.shr(8)

    operator fun plus(o: Antenna): Antenna {
        // The place belongs to the strongest that has one.
        val stronger = if (place == null) o else if (o.place == null) this else if (rank(o.best) > rank(best)) o else this
        return copy(mhz = mhz ?: o.mhz, best = if (rank(o.best) > rank(best)) o.best else best, times = times + o.times, first = minOf(first, o.first), place = stronger.place, code = code ?: o.code,
            bustle = if (bustle.isEmpty()) o.bustle else if (o.bustle.isEmpty()) bustle else bustle.zip(o.bustle, Int::plus))
    }

    private fun rank(power: Int) = if (power == 0) Int.MIN_VALUE else power
}

fun List<Antenna>.joined(): List<Antenna> = groupBy { it.operator to it.id }.values.map { same -> same.reduce(Antenna::plus) }.sortedByDescending { it.times }

/** The most of something in a scan. */
@Serializable
data class Peak(val value: Double, val step: Int, val place: Place? = null)

/** What the senses of a long scan left, for the pages that look at all scans. In [cells], per step, the position of the cell in [antennas], or -1. */
@Serializable
data class Survey(val at: Long, val over: Boolean, val antennas: List<Antenna>, val cells: List<Int>, val powers: List<Int>, val peaks: Map<String, Peak>, val spots: List<ReachSpot> = emptyList(),
    /** Only until it is added to its [WholeDay]. */ @Transient val traces: List<Trace> = emptyList())

/** The short scans are only added up, as there are too many to keep each. */
@Serializable
data class SurveyBook(val rules: Int = 0, val shortUpTo: Long = 0, val short: List<Antenna> = emptyList(), val long: List<Survey> = emptyList(), /** Of the short scans, and of [OpenTape]. */ val spots: List<ReachSpot> = emptyList(),
    /** How far the files of [OpenTape] are read: their cells are in [short]. */ val openUpTo: Long = 0,
    /** The most of each [Feat] in every hour since 1970, in the short scans and while the app was open. */ val hours: Map<String, Map<Long, OpenPeak>> = emptyMap()) {
    fun allSpots() = (spots + long.flatMap { it.spots }).joinedSpots()
    fun antennas() = (short + long.flatMap { it.antennas }).joined()

    fun withShort(upTo: Long, new: List<Survey>) = adding(new, true).copy(shortUpTo = upTo)
    /** With what was measured while the app was open, until [upTo]. */
    fun withOpen(upTo: Long, new: List<Survey>) = adding(new, false).copy(openUpTo = upTo)

    private fun adding(new: List<Survey>, scans: Boolean): SurveyBook {
        val all = hours.mapValuesTo(HashMap()) { HashMap(it.value) }
        for (one in new) for ((name, peak) in one.peaks) {
            // A count of antennas is only fair between scans, which are equally long.
            if (name == Feat.CELLS.name) continue
            val at = one.at + peak.step * STEP_MS
            all.getOrPut(name) { HashMap() }.merge(at / HOUR_MS, OpenPeak(peak.value, at, peak.place, one.at.takeIf { scans })) { a, b -> if (b.value > a.value) b else a }
        }
        return copy(hours = all, short = (short + new.flatMap { it.antennas }).joined(), spots = (spots + new.flatMap { it.spots }).joinedSpots())
    }

    /** All that is known of it: one for each long scan, and one for each hour of the rest. */
    private fun all(feat: Feat): List<Record> =
        long.mapNotNull { one -> one.peaks[feat.name]?.let { Record(feat, it.value, one.at + it.step * STEP_MS, it.place, one.at) } } +
            hours[feat.name].orEmpty().values.map { Record(feat, it.value, it.at, it.place, it.scan) }

    /** The most of each [Feat], whenever it was. */
    fun records(): List<Record> = Feat.entries.mapNotNull { feat -> all(feat).filter { it.value > 0 }.maxByOrNull { it.value } }

    /** The most in each hour that has any, the oldest first; in each day if there are more than [most] hours. Antennas: each long scan. */
    fun bars(feat: Feat, most: Int = 60): List<Record> {
        val all = all(feat).sortedBy { it.at }
        if (feat == Feat.CELLS) return all
        fun top(by: (Record) -> Any) = all.groupBy(by).values.map { same -> same.maxBy { it.value } }
        return top { it.at / HOUR_MS }.let { if (it.size <= most) it else top { one -> dayAt(one.at) } }
    }
}

private const val HOUR_MS = 3_600_000L

/** The most of something in an hour. [at]: the date; [scan]: the start of the short scan, null while the app was open. */
@Serializable
data class OpenPeak(val value: Double, val at: Long, val place: Place? = null, val scan: Long? = null)

/** [scan]: the start of the scan that has it; null if it was measured while the app was open. */
data class Record(val feat: Feat, val value: Double, val at: Long, val place: Place?, val scan: Long?)

private fun Survey.bare() = copy(traces = emptyList())

/** What a record is about: a [Sense] with a measure, or the number of cells. */
enum class Feat(val sense: Sense?, val label: String, val unit: String) {
    SKY(Sense.SKY, "most satellites", "satellites"),
    MAGNET(Sense.MAGNET, "strongest magnetic spot", "µT"),
    LIGHT(Sense.LIGHT, "brightest moment", "lux"),
    SPEED(Sense.PLACE, "fastest", "km/h"),
    SHAKE(Sense.SHAKE, "most shaken", "m/s²"),
    CELLS(null, "most antennas in one scan", "antennas"),
}

/** [placeAt]: where the phone was in a step. [often]: cells were read more often than every 10 s, as on a live page, and count once in each step. */
fun surveyOf(at: Long, over: Boolean, lines: () -> Sequence<String>, often: Boolean = false, placeAt: (Int) -> Place?): Survey {
    val heard = HashMap<String, ArrayList<Pair<Int, Cell>>>()
    val cells = ArrayList<Pair<String?, Int>>()
    val reaches = ArrayList<Int?>()
    for (line in lines()) {
        mobileOf(line)?.reach?.let { reach ->
            val step = ((line.split('\t', limit = 3)[1].toLongOrNull() ?: return@let).coerceAtLeast(0) / STEP_MS).toInt()
            if (step >= STEPS) return@let
            while (reaches.size <= step) reaches += null
            reaches[step] = maxOf(reaches[step] ?: 0, reach.ordinal)
        }
        val cell = servingOf(line) ?: continue
        val step = ((line.split('\t', limit = 3)[1].toLongOrNull() ?: continue).coerceAtLeast(0) / STEP_MS).toInt()
        if (step >= STEPS) continue
        heard.getOrPut(cell.id) { ArrayList() } += step to cell
        while (cells.size <= step) cells += null to 0
        cells[step] = cell.id to (cell.power ?: 0)
    }
    val places = HashMap<Int, Place?>()
    fun place(step: Int) = places.getOrPut(step) { placeAt(step) }
    val antennas = heard.map { (id, readings) ->
        val all = if (often) readings.groupBy { it.first }.values.map { same -> same.maxBy { it.second.power ?: Int.MIN_VALUE } } else readings
        val (step, best) = all.maxBy { it.second.power ?: Int.MIN_VALUE }
        Antenna(id, best.operator, best.channel?.takeIf { !best.modern }?.let(::megahertzOf), best.modern, best.power ?: 0, all.size, at + step * STEP_MS, place(step), best.code,
            all.mapNotNull { it.second.telling }.map(::bustleOf).let { told -> if (told.isEmpty()) emptyList() else Bustle.entries.map { one -> told.count { it == one } } })
    }.sortedByDescending { it.times }
    val index = antennas.withIndex().associate { it.value.id to it.index }
    val traces = tracesOf(lines()).associateBy { it.sense }
    val peaks = Feat.entries.mapNotNull { feat ->
        if (feat.sense == null) return@mapNotNull (feat.name to Peak(antennas.size.toDouble(), 0, null)).takeIf { antennas.isNotEmpty() }
        val steps = traces.getValue(feat.sense).steps
        val step = steps.indices.filter { steps[it] != null }.maxByOrNull { steps[it]!! } ?: return@mapNotNull null
        feat.name to Peak(steps[step]!!, step, place(step))
    }.toMap()
    return Survey(at, over, antennas, cells.map { index[it.first] ?: -1 }, cells.map { it.second }, peaks, spotsOf(reaches, ::place).joinedSpots(), traces.values.toList())
}

/** Raise it after changing what is read: all scans are then read again. */
private const val READ = 4

/** What [Survey] tells of all scans. files/surveys.json has places, and can be made again from the scans. */
object Surveys {
    private val file = jsonFile<SurveyBook>("surveys")
    private val state = MutableStateFlow(SurveyBook())
    val book: StateFlow<SurveyBook> = state
    private val left = MutableStateFlow(0)
    val reading: StateFlow<Int> = left
    private var loaded = false
    private val filling = Mutex()

    private fun load(context: Context) {
        if (loaded) return
        file.read(context)?.takeIf { it.rules == READ }?.let { state.value = it }
        loaded = true
    }

    /** What was measured until this moment while the app was open, so that it is on the page at once. */
    suspend fun countOpen(context: Context) {
        OpenTape.cut()
        filling.withLock {
            load(context)
            readOpen(context)
        }
    }

    private fun readOpen(context: Context) {
        val files = OpenTape.starts(context, state.value.openUpTo).ifEmpty { return }
        val scans = Recordings.all.value.map { it.at..it.at + it.length } + History.all.value.map { it.at..it.at + SNAP_MS }
        files.chunked(10).forEach { some ->
            val new = some.mapNotNull { at -> OpenTape.logText(context, at)?.let { openSurveyOf(at, it.lineSequence(), scans) } }
            WholeDays.add(context, new.map { wholeDaysOf(it.at, it.traces) })
            save(context) { it.withOpen(some.last(), new.map(Survey::bare)) }
        }
    }

    suspend fun fill(context: Context, kept: List<Kept>, snaps: List<Snap>) = filling.withLock {
        load(context)
        // As in NetNames: one that may still go on is read again each time.
        val until = System.currentTimeMillis() - LISTEN_MS - 2 * 60_000
        val done = state.value.long.filter { it.over }.mapTo(HashSet()) { it.at }
        val long = kept.filter { it.at !in done }.sortedBy { it.at }
        val short = snaps.filter { it.at > state.value.shortUpTo && it.at != Scanner.tapeAt }.sortedBy { it.at }
        left.value = long.size + short.size
        try {
            long.chunked(5).forEach { some ->
                val new = some.mapNotNull { one ->
                    left.value--
                    val text = Recordings.logText(context, one.at) ?: return@mapNotNull null
                    surveyOf(one.at, one.at < until, { text.lineSequence() }, placeAt = placesOf(context, one.at))
                }
                WholeDays.add(context, new.map { wholeDaysOf(it.at, it.traces) })
                save(context) { old -> old.copy(long = (old.long.filter { it.at !in new.map(Survey::at) } + new.map(Survey::bare)).sortedBy { it.at }) }
            }
            short.chunked(40).forEach { some ->
                val new = some.mapNotNull { one ->
                    left.value--
                    val text = History.logText(context, one.at) ?: return@mapNotNull null
                    surveyOf(one.at, true, { text.lineSequence() }, placeAt = placesOf(context, one.at))
                }
                WholeDays.add(context, new.map { wholeDaysOf(it.at, it.traces) })
                save(context) { it.withShort(some.last().at, new.map(Survey::bare)) }
            }
        } finally {
            left.value = 0
        }
        readOpen(context)
    }

    private fun placesOf(context: Context, at: Long): (Int) -> Place? {
        val scan by lazy { readScan(context, at, log = false) }
        return { step -> scan?.let { one -> Crowd.levelsAt(step).let { placeOf(it, one.fixes) ?: Whereabouts.placeIn(context, one, it) } } }
    }

    private fun save(context: Context, change: (SurveyBook) -> SurveyBook) {
        state.value = change(state.value).copy(rules = READ)
        file.write(context, state.value)
    }
}
