package uk.co.ekult.around

import kotlin.math.sqrt

/** Without moving for this long, a walk rests. Longer than a red light or the stop of a tram. */
const val REST_AFTER_MS = 3 * 60_000L
/** A walk that somebody forgot to end. */
const val WALK_ENDS_MS = 3 * 3_600_000L
/** In %: below it a walk ends by itself. */
const val WALK_BATTERY = 15

private const val FIX_WINDOW_MS = 10_000L
private const val FIXES = 4
/** In m/s. In our own walks GPS said 0.7 to 1.4 on foot, and 0.0 when standing. */
private const val GOING = 0.5f
private const val GOOD_METRES = 40f
private const val SHAKE_WINDOW_MS = 5_000L
private const val SAMPLES = 10
/** In m/s². Sitting with the phone in the hand stays below it, apart from single jolts. */
private const val SHAKING = 0.8
private const val SHAKES = 3

/**
 * Whether the phone goes somewhere: by the speed GPS measures (also in a bus), or, where there is no GPS, by the shaking of steps.
 * Times in ms since the phone started. Nothing of it needs a permission for steps.
 */
class Motion(private val start: Long) {
    private val speeds = ArrayDeque<Pair<Long, Float>>()
    private var windowAt = start
    private var count = 0
    private var sum = 0.0
    private var squares = 0.0
    private var shakes = 0

    /** When it was last seen moving. */
    var movedAt: Long? = null
        private set

    fun stillFor(now: Long) = now - (movedAt ?: start)

    /** One position. One fast value alone is a mistake of GPS. */
    fun fix(t: Long, speed: Float?, accuracy: Float) {
        if (speed == null || accuracy > GOOD_METRES) return
        speeds += t to speed
        while (speeds.first().first <= t - FIX_WINDOW_MS) speeds.removeFirst()
        if (speeds.size >= FIXES && speeds.map { it.second }.sorted()[(speeds.size - 1) / 2] >= GOING) movedAt = t
    }

    /** One reading of the acceleration. Taking the phone out of a pocket is not walking: it must go on for 15 s. */
    fun shake(t: Long, x: Float, y: Float, z: Float) {
        if (t - windowAt >= SHAKE_WINDOW_MS) {
            val mean = if (count == 0) 0.0 else sum / count
            val spread = if (count < SAMPLES) 0.0 else sqrt((squares / count - mean * mean).coerceAtLeast(0.0))
            // After a hole in the readings it starts to count again.
            shakes = if (spread >= SHAKING && t - windowAt < 2 * SHAKE_WINDOW_MS) shakes + 1 else 0
            if (shakes >= SHAKES) movedAt = t
            windowAt = t
            count = 0
            sum = 0.0
            squares = 0.0
        }
        val size = sqrt((x * x + y * y + z * z).toDouble())
        count++
        sum += size
        squares += size * size
    }
}
