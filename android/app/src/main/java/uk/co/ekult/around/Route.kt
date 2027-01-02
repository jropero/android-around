package uk.co.ekult.around

import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlinx.serialization.Serializable

/** Where the phone was. [t] in ms since the scan began, [accuracy] in metres. */
@Serializable
data class Fix(val t: Long, val lat: Double, val lon: Double, val accuracy: Float)

/** Where the phone was when it heard something best: the thing itself may be tens of metres away. [about]: not measured, but worked out (see [WifiMap]). */
@Serializable
data class Place(val lat: Double, val lon: Double, val accuracy: Int, val about: Boolean = false) {
    val text get() = "%.5f, %.5f".format(Locale.ROOT, lat, lon)
    val says get() = "${if (about) "about " else ""}$text, within $accuracy m"
}

/** [levels]: as in [Heard]. Null without a good position at that time. */
fun placeOf(levels: List<Int>, fixes: List<Fix>): Place? {
    val step = levels.indices.filter { levels[it] != 0 }.maxByOrNull { levels[it] } ?: return null
    val at = Route.middle(step)
    return fixes.filter { it.accuracy <= GOOD_METRES && abs(it.t - at) <= GAP_MS }.minByOrNull { abs(it.t - at) }?.let { Place(it.lat, it.lon, it.accuracy.toInt()) }
}

/** Metres on foot and faster than that, and the minutes without moving. */
data class Pace(val walked: Int, val rode: Int, val still: Int)

/** On a flat map, in metres east and north of the first position. */
data class Spot(val x: Double, val y: Double) {
    fun to(other: Spot) = hypot(x - other.x, y - other.y)
}

/** GPS trembles: less than this, or than its own doubt, is not walking. */
private const val STILL_METRES = 8.0
const val GOOD_METRES = 40f
private const val GAP_MS = 25_000L
/** In a minute: nobody walks as fast as this (8 km/h). */
private const val RIDE_METRES = 130
/**
 * Heard as strongly as this, it is some 10 to 30 m away at most. One that stands still is heard far before and far after it is passed,
 * but only strongly close to it: so strong signals at places this far apart mean that it moved too.
 */
private const val STRONG = -80
const val ALONG_METRES = 150

/** The way walked during a scan. */
class Route(fixes: List<Fix>) {
    private class Point(val t: Long, val spot: Spot, val walked: Double)

    private val points: List<Point>

    init {
        val good = fixes.filter { it.accuracy <= GOOD_METRES }.sortedBy { it.t }
        val first = good.firstOrNull()
        var anchor = Spot(0.0, 0.0)
        var walked = 0.0
        points = good.map { fix ->
            val north = (fix.lat - first!!.lat) * 111_320
            val east = (fix.lon - first.lon) * 111_320 * cos(first.lat * PI / 180)
            val spot = Spot(east, north)
            val moved = anchor.to(spot)
            if (moved >= maxOf(STILL_METRES, fix.accuracy.toDouble())) {
                walked += moved
                anchor = spot
            }
            Point(fix.t, spot, walked)
        }
    }

    val spots get() = points.map { it.spot }
    /** By the minute. Only those with a position count. */
    val pace: Pace by lazy {
        val minutes = points.groupBy { it.t / 60_000 }.toSortedMap()
        var before = 0.0
        val each = minutes.values.map { same -> (same.last().walked - before).also { before = same.last().walked } }
        Pace(each.filter { it < RIDE_METRES }.sum().toInt(), each.filter { it >= RIDE_METRES }.sum().toInt(), each.count { it < STILL_METRES })
    }
    val metres get() = points.lastOrNull()?.walked?.toInt() ?: 0

    private fun near(t: Long) = points.minByOrNull { kotlin.math.abs(it.t - t) }?.takeIf { kotlin.math.abs(it.t - t) <= GAP_MS }

    /** Null while there was no good position. */
    fun spotAt(t: Long): Spot? = near(t)?.spot
    fun walkedAt(t: Long): Int? = near(t)?.walked?.toInt()

    /** Between the two places furthest from each other where it was heard, in a straight line. Null without positions. */
    fun span(levels: List<Int>): Int? {
        val spots = levels.indices.filter { levels[it] != 0 }.mapNotNull { spotAt(middle(it)) }.distinct()
        if (spots.isEmpty()) return null
        return spots.maxOf { a -> spots.maxOf { b -> a.to(b) } }.toInt()
    }

    companion object {
        fun middle(step: Int) = step * STEP_MS + STEP_MS / 2
    }
}

/** Was close at places far apart. */
fun wentAlong(sight: Sight, route: Route?) = (route?.span(sight.levels.map { if (it >= STRONG) it else 0 }) ?: 0) >= ALONG_METRES

/**
 * Very rough, in metres: between many walls and none, for a usual sender (-59 dBm at one metre).
 * Bodies, pockets and strong or weak senders can put it outside of this.
 */
fun roughMetres(level: Int): IntRange {
    fun metres(loss: Double) = 10.0.pow((-59 - level) / (10 * loss))
    val (low, high) = listOf(metres(3.5), metres(2.0)).sorted()
    return low.toInt()..maxOf(1, high.toInt())
}

fun distanceText(level: Int) = roughMetres(level).let { if (it.last <= 1) "about 1 m" else "about ${maxOf(1, it.first)} to ${it.last} m" }

enum class Trend(val label: String) { CLOSER("coming closer"), AWAY("moving away") }

/** The last 10 s against those of 20 to 40 s ago. Who of both moves is not known. */
fun trendOf(history: List<Int?>): Trend? {
    if (history.size < 30) return null
    fun mean(part: List<Int?>) = part.filterNotNull().takeIf { it.size >= 4 }?.average()
    val now = mean(history.takeLast(10)) ?: return null
    val before = mean(history.dropLast(20).takeLast(20)) ?: return null
    return if (now - before >= 6) Trend.CLOSER else if (before - now >= 6) Trend.AWAY else null
}
