package uk.co.ekult.around

import kotlinx.serialization.Serializable

// 4G or 5G: what is really used, and not only what the sign of the phone says.

/** How much of 5G there is. Do not reorder: saved by its number. */
enum class Reach(val label: String, val says: String) {
    NONE("only 4G", "Only 4G here"),
    POSSIBLE("5G possible", "5G is possible, but not in use"),
    HEARD("5G heard", "5G is heard, perhaps in use"),
    USED("5G in use", "5G is in use"),
}

/** No 4G channel is wider (3GPP 36.101), so a wider one is 5G. */
private const val WIDEST_4G = 20_000

/**
 * The mobile data at one moment. [network]: LTE, NR (only 5G) or other. [sign]: whether the phone shows 5G. [power]: of 5G, dBm.
 * [widths]: of the channels that were joined last, in kHz; which of them are 5G is only known for wide ones. Android leaves them there
 * when the connection rests, so they count only if data [flows].
 */
data class Mobile(val network: String, val sign: Boolean, val power: Int? = null, val clean: Int? = null, val widths: List<Int> = emptyList(), val flows: Boolean = false) {
    val joined get() = if (flows) widths else emptyList()

    /** Null if it is neither 4G nor 5G. Operators show the sign also where 5G is only possible: it proves nothing. */
    val reach: Reach? get() = when {
        network == "NR" || joined.any(::isWide) -> Reach.USED
        network != "LTE" -> null
        power != null -> Reach.HEARD
        sign -> Reach.POSSIBLE
        else -> Reach.NONE
    }
    val megahertz get() = joined.sum() / 1000

    /** The parts of an n line after its time. */
    fun parts(): Array<Any?> = arrayOf(network, if (sign) 1 else 0, power, clean, widths.joinToString(","), if (flows) 1 else 0)
}

fun isWide(width: Int) = width > WIDEST_4G

/** From an n line of a raw log. */
fun mobileOf(line: String): Mobile? {
    val p = line.split('\t')
    if (p[0] != "n" || p.size < 8) return null
    return Mobile(p[2], p[3] == "1", p[4].toIntOrNull()?.takeIf { it in -140..-40 }, p[5].toIntOrNull()?.takeIf { it in -30..50 }, p[6].split(',').mapNotNull { it.toIntOrNull() }.filter { it > 0 }, p[7] == "1")
}

/** Where there was how much of 5G. [times]: minutes of long scans, and short scans. */
@Serializable
data class ReachSpot(val reach: Int, val times: Int, val place: Place? = null)

/** Of each minute the step with the most, as it comes and goes. [reaches]: per step. */
fun spotsOf(reaches: List<Int?>, placeAt: (Int) -> Place?): List<ReachSpot> = reaches.indices.chunked(6).mapNotNull { minute ->
    minute.filter { reaches[it] != null }.maxByOrNull { reaches[it]!! }?.let { ReachSpot(reaches[it]!!, 1, placeAt(it)) }
}

/** Those within about 50 m are one, so that a place where one stays does not fill the file. */
fun List<ReachSpot>.joinedSpots(): List<ReachSpot> = groupBy { one -> Triple(one.reach, one.place?.let { Math.round(it.lat * 2_000) }, one.place?.let { Math.round(it.lon * 1_400) }) }
    .values.map { same -> same.first().copy(times = same.sumOf { it.times }) }
