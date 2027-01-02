package uk.co.ekult.around

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** A circle of the radar: the signal at it, its part of the way out, and about how far away that is. */
internal class Circle(val level: Int, val part: Float, val metres: Int? = null)

/**
 * On the street 8 of 10 devices are between -85 and -100 dBm, so these get most of the circles.
 * The metres are measured, not worked out: the middle values of 32 devices that were passed by in 7 walks.
 * A half of them was between 0.5 and 2 times as far away, so they are only a rough guide.
 */
internal val CIRCLES = listOf(
    Circle(-60, 0.25f), Circle(-75, 0.4f, 5), Circle(-83, 0.55f, 10), Circle(-89, 0.7f, 20), Circle(-95, 0.85f, 30), Circle(-102, 1f),
)

/** From 0.1 (next to the phone) to 1 (hardly heard). */
internal fun farness(level: Int): Float {
    if (level >= -40) return 0.1f
    var inner = Circle(-40, 0.1f)
    for (outer in CIRCLES) {
        if (level >= outer.level) return inner.part + (outer.part - inner.part) * (inner.level - level) / (inner.level - outer.level)
        inner = outer
    }
    return 1f
}

/** What the radar shows: up to the circle number [outer] of [CIRCLES], which is then the edge. */
internal class Zoom(val outer: Int = CIRCLES.lastIndex) {
    val circles get() = CIRCLES.take(outer + 1)
    fun partOf(circle: Circle) = circle.part / CIRCLES[outer].part
    fun partOf(level: Int) = (farness(level) / CIRCLES[outer].part).coerceIn(0.1f, 1f)
    fun has(level: Int) = outer == CIRCLES.lastIndex || level >= CIRCLES[outer].level

    companion object {
        /** So that all of [levels] are inside. It gets smaller than [before] only if they are well inside, or it would go to and fro. */
        fun on(levels: List<Int>, before: Zoom?): Zoom {
            val weakest = levels.minOrNull() ?: return before ?: Zoom()
            fun outer(level: Int) = CIRCLES.indexOfFirst { level >= it.level }.let { if (it < 0) CIRCLES.lastIndex else it }
            val now = outer(weakest)
            return if (before != null && now < before.outer && outer(weakest - 3) >= before.outer) before else Zoom(now)
        }
    }
}

/** The nearest, who all have a name in the radar. */
internal const val NEAR = 24
/** From more than so many on, the radar opens as on the street. */
internal const val CROWD = 40
/** On the street only so many of the nearest have a name, besides the rare ones. */
internal const val NAMED = 12

internal fun nearest(sights: List<Sight>, count: Int = NEAR) = sights.sortedWith(compareBy({ -it.level }, { it.id })).take(count)

/** A part of the circle, in turns. */
internal class Sector(val from: Double = 0.0, val size: Double = 1.0)

/**
 * Each group gets as much of the circle as it has marks, but never less than a tenth. What was given [before] stays until it is
 * clearly wrong, or everything would turn a little each second.
 */
internal fun sectorsFor(counts: List<Int>, before: List<Sector>?): List<Sector> {
    val least = 0.1
    val shares = counts.map { least + (1 - least * counts.size) * it / maxOf(1, counts.sum()) }
    if (before != null && before.size == shares.size && shares.indices.all { abs(shares[it] - before[it].size - GAP) < 0.07 }) return before
    var from = 0.6
    return shares.map { share -> Sector(from, share - GAP).also { from += share } }
}

/** Between two groups. */
private const val GAP = 0.02

/** Always the same for one device, as long as there is room: the real direction is not known. In turns. */
private fun turnOf(id: String) = ((id.hashCode() * -0x61c88647) ushr 8) / (1 shl 24).toDouble()

/** One mark of the radar. [part] of the way out, [half] its size, [width] of its name or 0 for none, [first] of those that get their name. */
internal class Blip(val id: String, val part: Float, val half: Float, val width: Float, val first: Int = 0, val sector: Sector = Sector(), val height: Float)

/** Where a mark is, and the left and top of its name, if there is room for it. */
internal class BlipAt(val x: Float, val y: Float, val left: Float, val top: Float, val named: Boolean)

internal class Area(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    fun meets(o: Area) = left < o.right && o.left < right && top < o.bottom && o.top < bottom
}

/**
 * Gives each mark of the radar a place of its own. Only the direction is chosen, as it means nothing:
 * the way to the middle always tells the signal, but for [SHIFT] where it is full: less than a signal changes by itself. Marks stay where they were if they can.
 * When there is no room left for all names, those with the highest [Blip.first] and the nearest have theirs.
 */
internal class Spread {
    private val turns = HashMap<String, Double>()
    private var named = emptySet<String>()

    /** The radar is a square of [side]; [taken] is where something else is written. */
    fun place(marks: List<Blip>, side: Float, taken: List<Area> = emptyList()): Map<String, BlipAt> {
        if (turns.size > 2000) turns.keys.retainAll(marks.mapTo(HashSet()) { it.id })
        val places = LinkedHashMap<String, BlipAt>()
        val xs = FloatArray(marks.size)
        val ys = FloatArray(marks.size)
        val halves = FloatArray(marks.size)
        val dots = ArrayList<Area>()
        val names = ArrayList(taken)
        for (mark in marks.sortedWith(compareBy({ it.width == 0f }, { -it.first }, { it.id !in named }, { it.part }, { it.id }))) {
            // Where it begins, as a part of its sector.
            val start = turns[mark.id] ?: turnOf(mark.id)
            // Between its edge and that of any other.
            val enough = mark.half * 0.4f
            var best = BlipAt(side / 2, side / 2, 0f, 0f, false)
            var bestTurn = start
            var bestRoom = Float.NEGATIVE_INFINITY
            search@ for (shift in SHIFTS) for (i in 0 until TRIES) {
                val reach = (mark.part + shift).coerceIn(0.05f, 1f) * side / 2 * REACH
                // To both sides in turn, so that it moves as little as possible.
                val turn = (start + (if (i % 2 == 0) i / 2 else -(i + 1) / 2) / TRIES.toDouble()).mod(1.0)
                val angle = (mark.sector.from + turn * mark.sector.size) * 2 * PI
                val x = side / 2 + (reach * cos(angle)).toFloat()
                val y = side / 2 + (reach * sin(angle)).toFloat()
                val dot = Area(x - mark.half, y - mark.half, x + mark.half, y + mark.half)
                val left = (x - mark.width / 2).coerceIn(0f, maxOf(0f, side - mark.width))
                val top = (y + mark.half).coerceAtMost(side - mark.height)
                if (mark.width > 0 && shift == 0f) {
                    val name = Area(left, top, left + mark.width, top + mark.height)
                    if (dots.none { it.meets(dot) || it.meets(name) } && names.none { it.meets(dot) || it.meets(name) }) {
                        best = BlipAt(x, y, left, top, true)
                        bestTurn = turn
                        break@search
                    }
                }
                // Without its name: away from the other dots, and rather not on a name.
                var room = enough
                for (k in 0 until places.size) {
                    room = minOf(room, hypot(xs[k] - x, ys[k] - y) - halves[k] - mark.half)
                    if (room <= bestRoom) break
                }
                if (room > bestRoom && names.any { it.meets(dot) }) room -= enough
                if (room > bestRoom + 0.5f) {
                    bestRoom = room
                    best = BlipAt(x, y, left, top, false)
                    bestTurn = turn
                }
                // It cannot get better: with hundreds of dots this saves most of the work.
                if ((mark.width == 0f || shift != 0f) && room >= enough) break@search
            }
            turns[mark.id] = bestTurn
            xs[places.size] = best.x
            ys[places.size] = best.y
            halves[places.size] = mark.half
            places[mark.id] = best
            dots += Area(best.x - mark.half, best.y - mark.half, best.x + mark.half, best.y + mark.half)
            if (best.named) names += Area(best.left, best.top, best.left + mark.width, best.top + mark.height)
        }
        named = places.filterValues { it.named }.keys.toSet()
        return places
    }

    companion object {
        /** The outer circle, as a part of half the side. */
        const val REACH = 0.94f
        private const val TRIES = 72
        /** As a part of the way out: about 1 dB. */
        const val SHIFT = 0.03f
        private val SHIFTS = floatArrayOf(0f, 0.015f, -0.015f, SHIFT, -SHIFT)
    }
}
