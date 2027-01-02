package uk.co.ekult.around

import kotlin.math.roundToInt

// The mobile network at this moment.

/** One step of the timing advance: what light travels there and back in the time that 4G counts in. */
private const val ADVANCE_METRES = 78.12

/** From where to where the antenna is, in metres. The signal may have gone around by a wall, so it can also be nearer. */
fun metresOf(advance: Int): IntRange {
    fun tens(metres: Double) = (metres / 10).roundToInt() * 10
    return tens(advance * ADVANCE_METRES)..tens((advance + 1) * ADVANCE_METRES)
}

fun farText(advance: Int): String = metresOf(advance).let { if (advance == 0) "less than ${it.last} m away" else "about ${it.first} to ${it.last} m away" }

fun powerText(power: Int): String = when {
    power >= -85 -> "very strong"
    power >= -95 -> "strong"
    power >= -105 -> "fair"
    power >= -115 -> "weak"
    else -> "very weak"
}

fun Cell.air(): String = if (modern) "5G" else channel?.let(::megahertzOf)?.let { "$it MHz" } ?: "other"

/** What own scans know of a cell. [number]: its place in the list of all. A neighbour is only known by its code, and only if no other has the same. */
class KnownCell(val number: Int, val antenna: Antenna)

fun metOf(cell: Cell, all: List<Antenna>): KnownCell? {
    val at = if (cell.id.isNotEmpty()) all.indexOfFirst { it.id == cell.id && it.operator == cell.operator }
    else if (cell.code == null) -1 else all.indices.filter { all[it].code == cell.code }.singleOrNull() ?: -1
    return all.getOrNull(at)?.let { KnownCell(at + 1, it) }
}

/** One look at the network: who serves, and who else is heard, the strongest first. */
class Glimpse(val time: Long, val serving: Cell?, val others: List<Cell>, val mobile: Mobile? = null)

fun lookOf(time: Long, lines: List<String>): Glimpse {
    val cells = lines.mapNotNull(::cellOf)
    val serving = cells.firstOrNull { it.serving && it.id.isNotEmpty() }
    return Glimpse(time, serving, cells.filter { !it.serving && it.power != null && it.code != serving?.code }.distinctBy { it.code }.sortedByDescending { it.power }, lines.firstNotNullOfOrNull(::mobileOf))
}

/** When the phone was passed on, from one cell to another: their positions in [Glimpses.ids]. */
data class Handover(val time: Long, val from: Int, val to: Int)

/** The looks since the page was opened. Never changed, only replaced. */
class Glimpses(val all: List<Glimpse> = emptyList(), /** In the order in which they came. */ val ids: List<String> = emptyList(), val handovers: List<Handover> = emptyList(), val advance: Pair<Long, Int>? = null) {
    val last get() = all.lastOrNull()

    fun with(look: Glimpse): Glimpses {
        val id = look.serving?.id
        val before = all.lastOrNull { it.serving != null }?.serving?.id
        val known = if (id == null || id in ids) ids else ids + id
        val passed = if (id != null && before != null && id != before) handovers + Handover(look.time, known.indexOf(before), known.indexOf(id)) else handovers
        // A distance belongs to the cell that gave it.
        val far = look.serving?.advance?.let { look.time to it } ?: advance.takeIf { id == null || id == before }
        return Glimpses((all + look).takeLast(MOST), known, passed, far)
    }

    companion object {
        const val EVERY_MS = 2_000L
        /** 5 minutes. */
        const val MOST = 150
    }
}
