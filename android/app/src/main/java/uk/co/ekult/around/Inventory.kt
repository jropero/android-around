package uk.co.ekult.around

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** What one sense left in the raw log of a scan, in words and as one measure over time. */
data class Trace(
    val sense: Sense,
    /** How many lines it wrote. */
    val count: Int,
    /** What it told in this scan. */
    val says: String,
    /** The measure in each step of 10 s; null where nothing was written. */
    val steps: List<Double?> = emptyList(),
    /** The first lines, as written. They can have names, addresses and positions. */
    val raw: List<String> = emptyList(),
    /** Parts of the whole, in %, instead of a measure over time. */
    val shares: List<Pair<String, Int>> = emptyList(),
    /** The sky when most satellites were used. */
    val sky: List<Satellite> = emptyList(),
    /** How many different devices, access points or cells. */
    val different: Int = 0,
)

/** [height]: 0 at the horizon, 90 above the head; [direction]: from north, clockwise; [strength]: 0 if it was not heard. */
data class Satellite(val system: String, val strength: Double, val height: Double, val direction: Double, val used: Boolean, /** Its number in its system. */ val number: Int = 0)

/** Everything a [RawLog] records, by the letter of its lines. [use]: where the app shows it, or null if no page does yet. */
enum class Sense(val letter: Char, val label: String, val about: String, val use: String?, val measure: String = "", val unit: String = "", val floor: Double = 0.0, /** The day since when it is recorded, if not always. */ val since: String? = null) {
    BLUETOOTH('b', "Bluetooth", "Every message of every device: who sent it, what it says, and how strong it arrived.", "Nearly all pages.", "messages"),
    WIFI('w', "Wi-Fi networks", "The list of access points, asked for about every 35 s, with all they say about themselves.", "The page \"networks\", and the hunt.", "access points"),
    LOAD('l', "how busy Wi-Fi is", "Many access points tell how many devices are connected and how full their channel is.", "The page \"networks\".", "access points"),
    OWN('o', "your own Wi-Fi", "The access point your phone was connected to, and how strong it was.", "Squares in the radar. Its strength over time is not shown.", "strength", "dBm", -100.0, since = "1 January 2027"),
    PLACE('g', "position", "GPS, every second: where you were, how exact, how high and how fast.", "Your way, walks and maps. Height is not shown.", "speed", "km/h"),
    SKY('s', "satellites", "Each navigation satellite in the sky: its system, strength and direction. Under a roof most get weak or disappear, so this may tell inside from outside. At the start of a scan none is used yet, also outside.", null, "satellites"),
    CELLS('c', "mobile network", "The antenna that serves your phone, and its neighbours. Several cells can be on one mast. Where the mast stands is not said.", null, "strength of the serving cell", "dBm", -140.0),
    MOBILE('n', "4G or 5G", "What your phone really uses. The sign at its top says 5G also where 5G is only possible. Several channels can be joined to be faster, mostly only while data flows.", "The pages of the antennas.", "channels together", "MHz", since = "2 January 2027"),
    MAGNET('m', "magnetic field", "The Earth alone gives 25 to 65 µT. More, or quick changes, come from iron, magnets or electric motors close by: also from a bag or a phone case. What it was cannot be known.", null, "strongest field", "µT"),
    TILT('r', "how the phone is held", "Which way the phone points and leans, every second.", null),
    SHAKE('a', "movement", "Acceleration, 5 times a second. Walking is a regular beat of almost 2 steps a second; a still phone shows only gravity.", "Walk mode feels with it whether you move. No page shows it.", "shaking", "m/s²", since = "1 January 2027"),
    TURN('y', "turning", "How fast the phone turns, 5 times a second. It tells more about your hand or pocket than about what is around.", null, "turning", "° per second", since = "1 January 2027"),
    LIGHT('i', "light", "What falls on the front of the phone, written when it changes. A lit room has about 50 to 500 lux, daylight outside thousands. Dark can be the night or your pocket.", null, "light", "lux", since = "1 January 2027"),
    PHONE('x', "the phone itself", "Every 10 s: screen, battery, charging, and which connections are on. It helps to understand gaps in the rest.", null, "battery", "%", since = "1 January 2027");

    companion object {
        val of = entries.associateBy { it.letter }
    }
}

/** From an s line of a raw log. */
fun skyOf(line: String): List<Satellite> = line.split('\t').drop(2).map { it.split(':') }.filter { it.size >= 6 }
    .map { Satellite(SYSTEMS[it[0]] ?: "other", it[2].toDoubleOrNull() ?: 0.0, it[3].toDoubleOrNull() ?: 0.0, it[4].toDoubleOrNull() ?: 0.0, it[5] == "1", it[1].toIntOrNull() ?: 0) }

private fun median(all: List<Double>): Double? = all.sorted().getOrNull(all.size / 2)
fun amountOf(value: Double) = if (abs(value) < 10 && value != 0.0) "%.1f".format(Locale.UK, value).removeSuffix(".0") else countText(value.roundToInt())

/** What one bar of the graph is. */
fun Trace.stepText(step: Int): String =
    "${span(step * STEP_MS)}: ${amountOf(steps[step] ?: 0.0)} ${sense.unit.ifEmpty { sense.measure }}"

private val SYSTEMS = mapOf("1" to "GPS", "2" to "SBAS", "3" to "GLONASS", "4" to "QZSS", "5" to "BeiDou", "6" to "Galileo", "7" to "NavIC")
/** By the number that Android gives to each system. */
fun systemOf(number: Int) = SYSTEMS["$number"] ?: "other"
private const val RAW_LINES = 3
private const val DARK = 1.0
/** Less than this is a phone that lies still, or nearly. */
private const val SHAKEN = 0.5

/** The numbers of a line from its third part on, or null if one is not a number. */
private fun numbers(p: List<String>, count: Int): List<Double>? =
    if (p.size < 2 + count) null else List(count) { p[2 + it].toDoubleOrNull() ?: return null }

private fun share(part: Int, all: Int) = if (all == 0) 0 else (100.0 * part / all).roundToInt()

/** Reads a whole raw log once. Every [Sense] is in the answer, also those that left nothing. */
fun tracesOf(lines: Sequence<String>, stepMs: Long = STEP_MS, slots: Int = STEPS, /** With empty steps until the end. */ full: Boolean = false): List<Trace> {
    val counts = HashMap<Sense, Int>()
    val raw = HashMap<Sense, ArrayList<String>>()
    val values = HashMap<Sense, HashMap<Int, ArrayList<Double>>>()
    val seen = HashMap<Sense, HashSet<String>>()
    val accuracy = ArrayList<Double>()
    val heights = ArrayList<Double>()
    val systems = HashSet<String>()
    var best = emptyList<Satellite>()
    var skies = 0
    var without = 0
    val operators = LinkedHashSet<String>()
    val turned = IntArray(3)
    val reaches = IntArray(Reach.entries.size)
    val states = ArrayList<PhoneState>()
    val bands = LinkedHashSet<String>()
    var resting = false
    var last = if (full) slots - 1 else 0

    for (line in lines) {
        if (line.length < 2 || line[1] != '\t') continue
        if (line[0] == 'p') resting = true
        val sense = Sense.of[line[0]] ?: continue
        val p = line.split('\t')
        // A cell can have been measured a little before the scan began.
        val step = ((p[1].toLongOrNull() ?: continue).coerceAtLeast(0) / stepMs).toInt().takeIf { it < slots } ?: continue
        counts[sense] = (counts[sense] ?: 0) + 1
        last = maxOf(last, step)
        raw.getOrPut(sense) { ArrayList() }.let { if (it.size < RAW_LINES) it += line }
        fun add(value: Double) { values.getOrPut(sense) { HashMap() }.getOrPut(step) { ArrayList() } += value }
        fun saw(what: String) = seen.getOrPut(sense) { HashSet() }.add(what)
        when (sense) {
            Sense.BLUETOOTH -> { add(1.0); if (p.size > 2) saw(p[2]) }
            // All points of a list have times of their own, so a step counts each of them once.
            Sense.WIFI -> if (p.size > 2) { saw(p[2]); add(p[2].hashCode().toDouble()) }
            Sense.LOAD -> if (p.size > 2) { saw(p[2]); add(p[2].hashCode().toDouble()) }
            Sense.OWN -> ownLinkOfLine(line)?.let { add(it.level.toDouble()); saw(it.bssid); bands += it.band }
            Sense.PLACE -> numbers(p, 5)?.let { (_, _, exact, height, speed) -> add(speed * 3.6); accuracy += exact; heights += height }
            Sense.SKY -> {
                val sky = skyOf(line)
                val used = sky.filter { it.used }
                used.mapTo(systems) { it.system }
                if (best.isEmpty() || used.size > best.count { it.used }) best = sky
                skies++
                if (used.isEmpty()) without++
                add(used.size.toDouble())
            }
            Sense.CELLS -> servingOf(line)?.let { cell -> saw(cell.id); operators += cell.operator; cell.power?.let { add(it.toDouble()) } }
            Sense.MOBILE -> mobileOf(line)?.let { mobile -> mobile.reach?.let { reaches[it.ordinal]++ }; add(mobile.megahertz.toDouble()); saw(mobile.widths.toString()) }
            Sense.MAGNET -> numbers(p, 3)?.let { (x, y, z) -> add(sqrt(x * x + y * y + z * z)) }
            Sense.TILT -> numbers(p, 2)?.let { (x, y) ->
                // How much of the way out of the screen points up.
                val up = 1 - 2 * (x * x + y * y)
                turned[if (up > 0.8) 0 else if (up < -0.8) 1 else 2]++
            }
            Sense.SHAKE -> numbers(p, 3)?.let { (x, y, z) -> add(sqrt(x * x + y * y + z * z)) }
            Sense.TURN -> numbers(p, 3)?.let { (x, y, z) -> add(Math.toDegrees(sqrt(x * x + y * y + z * z))) }
            Sense.LIGHT -> numbers(p, 1)?.let { add(it[0]) }
            Sense.PHONE -> stateOfLine(line)?.let { states += it; if (it.battery >= 0) add(it.battery.toDouble()) }
        }
    }

    fun stepsOf(sense: Sense): List<Double?> {
        val mine = values[sense] ?: return emptyList()
        val all = List(last + 1) { step ->
            val these = mine[step] ?: return@List null
            when (sense) {
                Sense.BLUETOOTH -> these.size.toDouble()
                Sense.WIFI, Sense.LOAD -> these.distinct().size.toDouble()
                Sense.SKY, Sense.MAGNET, Sense.LIGHT, Sense.MOBILE -> these.max()
                Sense.SHAKE -> these.average().let { mean -> sqrt(these.sumOf { (it - mean) * (it - mean) } / these.size) }
                else -> median(these)
            }
        }
        if (sense != Sense.LIGHT) return all
        // Nothing is written while it stays the same.
        var before: Double? = null
        return all.map { value -> (value ?: before).also { before = it } }
    }

    return Sense.entries.map { sense ->
        val count = counts[sense] ?: 0
        val steps = stepsOf(sense)
        val told = steps.filterNotNull()
        val different = seen[sense]?.size ?: 0
        val says = when {
            count == 0 && sense == Sense.PLACE && resting -> "No GPS: the phone was resting, and the last place was written again."
            count == 0 -> "Nothing in this scan." + (sense.since?.let { " It is recorded since $it." } ?: "")
            else -> when (sense) {
                Sense.BLUETOOTH -> "${countText(count)} messages from ${countText(different)} addresses."
                Sense.WIFI -> "${countText(different)} access points, in ${countOf(told.size, "list")}."
                Sense.LOAD -> "${countOf(different, "access point")} told it, ${countText(count)} times."
                Sense.OWN -> "Connected to ${countOf(different, "access point")}, on ${bands.joinToString(" and ")}."
                Sense.PLACE -> "${countOf(count, "position")}, mostly exact to ${median(accuracy)?.roundToInt()} m." +
                    if (told.isEmpty()) "" else " Mostly ${amountOf(median(told)!!)} km/h, at most ${amountOf(told.max())}."
                Sense.SKY -> if (without == skies) "None could be used: usually that means under a roof." else
                    "Up to ${told.max().roundToInt()} used at once, of ${systems.sorted().joinToString()}." + if (without == 0) "" else " None in ${share(without, skies)} % of the time."
                Sense.CELLS -> if (different == 0) "Only neighbours: no antenna served the phone." else
                    "${countOf(different, "cell")} served your phone" + (operators.filter { it.isNotEmpty() }.takeIf { it.isNotEmpty() }?.joinToString(prefix = ", of ") ?: "") + "."
                Sense.MOBILE -> (Reach.entries.lastOrNull { reaches[it.ordinal] > 0 }?.let { "At best: ${it.label}." } ?: "Neither 4G nor 5G.") +
                    if (told.isEmpty() || told.max() == 0.0) "" else " Up to ${told.max().roundToInt()} MHz together."
                Sense.MAGNET -> if (told.isEmpty()) "Not readable." else "Mostly ${amountOf(median(told)!!)} µT, at most ${amountOf(told.max())}."
                Sense.TILT -> turned.sum().let { all -> "Flat with the screen up ${share(turned[0], all)} % of the time, screen down ${share(turned[1], all)} %, leaning or upright ${share(turned[2], all)} %." }
                Sense.SHAKE -> "The phone was moved in ${share(told.count { it > SHAKEN }, told.size)} % of the time."
                Sense.TURN -> if (told.isEmpty()) "Not readable." else "Mostly ${amountOf(median(told)!!)}° per second, at most ${amountOf(told.max())}."
                Sense.LIGHT -> if (told.isEmpty()) "Not readable." else "Dark in ${share(told.count { it < DARK }, told.size)} % of the time, at most ${amountOf(values.getValue(sense).values.maxOf { it.max() })} lux."
                Sense.PHONE -> if (states.isEmpty()) "Not readable." else listOf(
                    "Screen on in ${share(states.count { it.screen }, states.size)} % of the time",
                    "battery ${states.first().battery} % to ${states.last().battery} %" + if (states.any { it.charging }) ", charging" else "",
                    "connected by ${states.map { it.network }.distinct().joinToString(" and ") { NETWORKS[it] ?: it }}",
                ).joinToString("; ") + "."
            }
        }
        val shares = if (sense == Sense.TILT && turned.sum() > 0) TURNED.mapIndexed { i, name -> name to share(turned[i], turned.sum()) } else emptyList()
        Trace(sense, count, says, steps, raw[sense].orEmpty(), shares, if (sense == Sense.SKY) best else emptyList(), different)
    }
}

private val TURNED = listOf("screen up", "screen down", "leaning or upright")
private val NETWORKS = mapOf("wifi" to "Wi-Fi", "mobile" to "mobile data", "offline" to "nothing", "other" to "something else")
