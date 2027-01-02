package uk.co.ekult.around

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt

const val LIVE_STEP_MS = 1_000L
const val LIVE_STEPS = 60

/** What was measured in the last minute, in the format of a [RawLog] but only in memory. Times count since the phone started. Only on one thread. */
class LiveLines : Lines {
    private class Line(val time: Long, val letter: String, val rest: String)

    private val lines = ArrayDeque<Line>()
    private val last = HashMap<String, Line>()
    /** The time of the result that each access point last gave: Android gives the same list several times. */
    private val seen = HashMap<String, String>()

    override fun line(vararg parts: Any?) {
        val letter = parts[0].toString()
        val time = (parts[1] as Number).toLong()
        if (letter == "w" || letter == "l") {
            val stamp = parts.last().toString()
            if (seen.put("$letter ${parts[2]}", stamp) == stamp) return
        }
        val line = Line(time, letter, parts.drop(2).joinToString("\t") { it?.toString().orEmpty() })
        lines += line
        // A neighbour must not hide the cell that serves.
        if (letter != "c" || servingOf("c\t0\t${line.rest}") != null) last[letter] = line
    }

    /** The minute until [now], as a log that starts with it. */
    fun window(now: Long): Window {
        val from = now - LIVE_STEPS * LIVE_STEP_MS
        lines.removeAll { it.time < from }
        // Light is written only when it changes.
        val light = last["i"]?.takeIf { it.time < from }?.let { "i\t0\t${it.rest}" }
        return Window(listOfNotNull(light) + lines.filter { it.time < now }.map { "${it.letter}\t${it.time - from}\t${it.rest}" }, last.mapValues { (letter, it) -> "$letter\t${it.time - from}\t${it.rest}" })
    }

    /** [last]: the newest line of each letter, also an older one. */
    class Window(val lines: List<String>, val last: Map<String, String>)
}

/** One sense now: [value] is null if nothing came lately. [steps]: those of its [trace], without small gaps. */
class Live(val trace: Trace, val steps: List<Double?>, val value: Double?, val detail: String, val line: String?) {
    val sense get() = trace.sense
}

/** So long a value counts until the next one, in steps: some are asked only every 2 s. */
private fun heldFor(sense: Sense) = when (sense) {
    Sense.CELLS, Sense.MOBILE -> 15
    Sense.BLUETOOTH, Sense.WIFI, Sense.LOAD -> 1
    else -> 5
}

/** Gaps of less than [most] steps take the value before them. */
fun held(steps: List<Double?>, most: Int): List<Double?> {
    var before: Double? = null
    var age = 0
    return steps.map { value ->
        if (value != null) { before = value; age = 0 } else age++
        value ?: before.takeIf { age < most }
    }
}

fun liveOf(window: LiveLines.Window): List<Live> = tracesOf(window.lines.asSequence(), LIVE_STEP_MS, LIVE_STEPS, full = true).map { trace ->
    val steps = held(trace.steps, heldFor(trace.sense))
    val value = when (trace.sense) {
        // Each list is only a part, and comes every 35 s.
        Sense.WIFI, Sense.LOAD -> trace.different.toDouble().takeIf { it > 0 }
        else -> steps.lastOrNull()
    }
    val line = window.last[trace.sense.letter.toString()]
    Live(trace, steps, value, line?.let { detailOf(trace.sense, it) }.orEmpty(), line)
}

/** What the newest line tells besides its measure. Without names or addresses. */
private fun detailOf(sense: Sense, line: String): String {
    val p = line.split('\t')
    return when (sense) {
        Sense.PLACE -> p.getOrNull(4)?.toDoubleOrNull()?.let { "exact to ${it.roundToInt()} m" }.orEmpty()
        Sense.SKY -> skyOf(line).let { sky -> "${sky.size} in the sky, ${sky.count { it.strength > 0 }} heard" }
        Sense.CELLS -> servingOf(line)?.let { cell -> listOfNotNull(cell.operator.ifEmpty { null }, if (cell.modern) "5G" else cell.channel?.let(::megahertzOf)?.let { "$it MHz" }).joinToString(", ") }.orEmpty()
        Sense.MOBILE -> mobileOf(line)?.reach?.label.orEmpty()
        Sense.WIFI -> "different ones in this minute"
        Sense.LOAD -> "of them tell how busy they are"
        Sense.OWN -> ownLinkOfLine(line)?.band.orEmpty()
        Sense.PHONE -> stateOfLine(line)?.let { if (it.charging) "charging" else "not charging" }.orEmpty()
        else -> ""
    }
}

/** How the phone is held. [heading]: where it points, in degrees from magnetic north; of its back when it stands [upright], else of its top. */
class Pose(val heading: Double, val upright: Boolean, val says: String)

/** From an r line: a turn as a quaternion, as Android gives it. */
fun poseOf(line: String): Pose? {
    val (x, y, z, w) = line.split('\t').drop(2).mapNotNull { it.toDoubleOrNull() }.takeIf { it.size >= 4 } ?: return null
    val up = 1 - 2 * (x * x + y * y)
    val upright = abs(up) < 0.5
    val angle = if (upright) atan2(-2 * (x * z + y * w), -2 * (y * z - x * w)) else atan2(2 * (x * y - z * w), 1 - 2 * (x * x + z * z))
    val says = when {
        up > 0.97 -> "flat, screen up"
        up < -0.97 -> "flat, screen down"
        upright -> "standing"
        up > 0 -> "leaning, screen up"
        else -> "leaning, screen down"
    }
    return Pose((Math.toDegrees(angle) + 360) % 360, upright, says)
}

private val POINTS = listOf("north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west")
fun directionOf(heading: Double) = POINTS[((heading + 22.5) / 45).toInt() % 8]
