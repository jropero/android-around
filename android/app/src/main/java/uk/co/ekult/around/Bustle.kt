package uk.co.ekult.around

// How busy an antenna seems: a guess from the quality of its signal (RSRQ), as no antenna tells it.

/** Do not reorder: [Antenna.bustle] is saved in this order. */
enum class Bustle(val label: String, val says: String) {
    QUIET("quiet", "Seems quiet"),
    SOME("in between", "Seems neither quiet nor busy"),
    BUSY("busy", "Seems busy"),
}

/** With more noise, other antennas change the quality as much as its own traffic does. */
private const val CLEAN_ENOUGH = 15
/** Fewer readings say nothing about an antenna. */
private const val ENOUGH = 3

/** [quality]: RSRQ, dB. An antenna that sends only what it must has about -3 to -6, one that sends all the time about -11 (3GPP 36.214, without noise). */
fun bustleOf(quality: Int): Bustle = if (quality >= -6) Bustle.QUIET else if (quality >= -9) Bustle.SOME else Bustle.BUSY

/** The quality, only if it tells how busy the cell is. */
val Cell.telling: Int? get() = quality?.takeIf { !modern && (clean ?: return@takeIf false) >= CLEAN_ENOUGH }

/** The middle of the last readings of the serving cell: a single one jumps. Null without enough of them. */
fun qualityNow(looks: List<Glimpse>, now: Long, lately: Long = 30_000): Int? {
    val id = looks.lastOrNull()?.serving?.id ?: return null
    return looks.filter { now - it.time <= lately && it.serving?.id == id }.mapNotNull { it.serving?.telling }.takeIf { it.size >= ENOUGH }?.sorted()?.let { it[it.size / 2] }
}

/** How it mostly was, in all scans. */
fun Antenna.mostly(): Bustle? = if (bustle.sum() < ENOUGH) null else Bustle.entries[bustle.indices.maxBy { bustle[it] }]
