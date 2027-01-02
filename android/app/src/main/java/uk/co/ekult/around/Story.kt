package uk.co.ekult.around

import kotlin.math.PI
import kotlin.math.cos

/** So many steps are heard together, as in the radar: 30 s. */
private const val TOGETHER = 3

/** How many of them were heard around each step of a scan. */
fun crowdByStep(levels: List<List<Int>>, steps: Int): List<Int> {
    val counts = IntArray(steps)
    levels.forEach { one -> for (step in 0 until steps) if ((maxOf(0, step - TOGETHER + 1)..step).any { (one.getOrNull(it) ?: 0) != 0 }) counts[step]++ }
    return counts.toList()
}

/** A place on the way, in metres east and north of its first one. [devices]: heard there. [joined]: the way from the one before is known. */
data class Stop(val x: Double, val y: Double, val devices: Int, val joined: Boolean)

/** A whole walk, in equal parts of [slot] ms from [at]: what was around and how far it went. Null where it rested, or where no position was known. */
class Story(val at: Long, val slot: Long, val devices: List<Int?>, val metres: List<Int?>, val stops: List<Stop>, private val north: Double, private val east: Double) {
    fun clock(i: Int) = clockText(at + i * slot)
    fun spotOf(place: Place) = Spot((place.lon - east) * METRES * cos(north * PI / 180), (place.lat - north) * METRES)

    companion object {
        const val METRES = 111_320.0
    }
}

/** More bars than this would be too thin. */
private const val MOST_BARS = 150
/** Without a position for so long, the way in between is not drawn as known. */
private const val LOST_MS = 60_000L

/** From its scans, the first one first. They are read one by one, as all together would take much memory. */
fun storyOf(scans: Sequence<Recording>, from: Long, to: Long): Story {
    val minutes = (to - from) / 60_000 + 1
    val slot = ((minutes + MOST_BARS - 1) / MOST_BARS) * 60_000
    val count = ((to - from) / slot + 1).toInt()
    val devices = arrayOfNulls<Int>(count)
    val metres = arrayOfNulls<Int>(count)
    val stops = mutableListOf<Stop>()
    var origin: Fix? = null
    var before = Long.MIN_VALUE
    scans.forEach { scan ->
        fun slotOf(t: Long) = ((scan.at + t - from) / slot).toInt().coerceIn(0, count - 1)
        val crowd = crowdByStep(scan.heard.map { it.levels }, stepsIn(scan.length))
        crowd.forEachIndexed { step, there -> slotOf(Route.middle(step)).let { devices[it] = maxOf(devices[it] ?: 0, there) } }
        val route = Route(scan.fixes)
        var walked = 0
        crowd.indices.forEach { step ->
            val until = route.walkedAt(Route.middle(step)) ?: return@forEach
            slotOf(Route.middle(step)).let { metres[it] = (metres[it] ?: 0) + until - walked }
            walked = until
        }
        scan.fixes.filter { it.accuracy <= GOOD_METRES }.sortedBy { it.t }.forEach { fix ->
            val first = origin ?: fix.also { origin = it }
            val time = scan.at + fix.t
            stops += Stop(
                (fix.lon - first.lon) * Story.METRES * cos(first.lat * PI / 180), (fix.lat - first.lat) * Story.METRES,
                crowd.getOrNull((fix.t / STEP_MS).toInt()) ?: crowd.lastOrNull() ?: 0, before != Long.MIN_VALUE && time - before <= LOST_MS,
            )
            before = time
        }
    }
    return Story(from, slot, devices.toList(), metres.toList(), stops, origin?.lat ?: 0.0, origin?.lon ?: 0.0)
}

/** Where a clock is written below the bars: about five times. */
fun clockLabels(count: Int, says: (Int) -> String): List<Pair<Int, String>> {
    val every = maxOf(1, (count + 4) / 5)
    return (0 until count step every).filter { it == 0 || count - it > every / 2 }.map { it to says(it) }.distinctBy { it.second }
}
