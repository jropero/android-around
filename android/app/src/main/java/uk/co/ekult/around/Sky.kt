package uk.co.ekult.around

import java.util.Locale
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// The satellites of this moment: what the page "satellites" says about them.

private const val EARTH_KM = 6371.0
private const val LIGHT_KM_S = 299_792.458
private const val STATIONARY_KM = 35_786

/** Who runs a system, and how high its satellites fly. [km]: null where they fly at different heights. */
enum class SkySystem(val label: String, val owner: String, val km: Int?, val about: String) {
    GPS("GPS", "United States", 20_200, "The first one, since 1978. Each goes around the Earth twice a day."),
    GALILEO("Galileo", "European Union", 23_222, "Run by civilians, and the most exact for everybody."),
    GLONASS("GLONASS", "Russia", 19_100, "Its paths go further north than the others."),
    BEIDOU("BeiDou", "China", null, "The largest. Some of its satellites stay high above Asia, and are low in the sky from Europe."),
    SBAS("SBAS", "several countries", STATIONARY_KM, "A helper that always stands above the same place on the equator. It sends corrections, made for aircraft."),
    QZSS("QZSS", "Japan", null, "Made to stand high above Japan."),
    NAVIC("NavIC", "India", STATIONARY_KM, "Covers India and around it.");

    companion object {
        fun of(name: String) = entries.find { it.label == name }
    }
}

/** What is known of one satellite. [launched]: a date, or only the year. [watts]: how strongly it sends, if known. */
class Known(val name: String, val launched: String, val model: String, val watts: Int?) {
    val year get() = launched.take(4)
}

/** By [key]. From the list that tools/lists.py makes; without it everything works, but nothing more is known. */
fun knownOf(lines: Sequence<String>): Map<String, Known> = lines.map { it.split('\t') }.filter { it.size >= 5 }
    .associate { it[0] to Known(it[1], it[2], it[3], it[4].toIntOrNull()) }

/** Two that a rocket left in a wrong orbit: their height changes all the time. */
private val LOPSIDED = setOf("Galileo 14", "Galileo 18")

/** Above the ground; null where it is not certain. The BeiDou ones fly in three kinds of orbit, which the [Known.model] tells. */
fun orbitKm(one: Satellite, known: Known?): Int? {
    val kind = SkySystem.of(one.system) ?: return null
    if (one.key in LOPSIDED) return null
    if (kind != SkySystem.BEIDOU) return kind.km
    return known?.model?.removePrefix("BDS-")?.let { if ("M" in it.take(3)) 21_528 else if ("G" in it.take(3) || "I" in it.take(3)) STATIONARY_KM else null }
}

/** From the phone to the satellite: nearest above the head, farther at the horizon. */
fun distanceKm(one: Satellite, known: Known?): Int? = orbitKm(one, known)?.let { km ->
    val height = Math.toRadians(one.height)
    val far = EARTH_KM + km
    val flat = EARTH_KM * cos(height)
    ((sqrt(far * far - flat * flat) - EARTH_KM * sin(height)) / 100).roundToInt() * 100
}

fun signalSeconds(km: Int) = "%.2f".format(Locale.UK, km / LIGHT_KM_S)

val Satellite.key get() = "$system $number"
val Satellite.heard get() = strength > 0

/** Where the phone is turned to, in degrees from magnetic north. [heading]: what is in front of who holds it. [height]: how high above the horizon its back points; below 0 towards the ground. */
data class Aim(val heading: Double, val height: Double)

/** From a turn as a quaternion, as Android gives it. */
fun aimOf(x: Double, y: Double, z: Double, w: Double): Aim {
    val up = 1 - 2 * (x * x + y * y)
    // Lying, its top points forwards; held up, its back does. In between both say the same.
    val angle = if (up > 0.7) atan2(2 * (x * y - z * w), 1 - 2 * (x * x + z * z)) else atan2(-2 * (x * z + y * w), -2 * (y * z - x * w))
    return Aim((Math.toDegrees(angle) + 360) % 360, Math.toDegrees(asin((-up).coerceIn(-1.0, 1.0))))
}

/** The angle in the sky between a satellite and where the phone points. */
fun awayFrom(one: Satellite, aim: Aim): Double {
    val a = Math.toRadians(one.height)
    val b = Math.toRadians(aim.height)
    val turn = Math.toRadians(one.direction - aim.heading)
    return Math.toDegrees(acos((sin(a) * sin(b) + cos(a) * cos(b) * cos(turn)).coerceIn(-1.0, 1.0)))
}

private const val POINTED = 20.0
private const val RAISED = 5.0

/** The satellite that the back of the phone points at, if it is held up. The compass may be wrong by 10 degrees, so it is the nearest. */
fun pointedAt(sky: List<Satellite>, aim: Aim?): Satellite? = aim?.takeIf { it.height > RAISED }
    ?.let { sky.minByOrNull { one -> awayFrom(one, it) }?.takeIf { one -> awayFrom(one, it) < POINTED } }

/** How good the view is. [says] tells only what the signals tell. */
enum class View(val says: String) {
    NOTHING("Nothing heard yet"),
    WEAK("Weak signals: something in the way"),
    FINDING("Heard well, working out the place"),
    PARTLY("Good, part of the sky is hidden"),
    CLEAR("A clear view of the sky"),
}

/** The four best are what counts: with four the phone knows where it is, and the time. */
fun viewOf(sky: List<Satellite>): View {
    val best = sky.map { it.strength }.filter { it > 0 }.sortedDescending().take(4)
    val four = if (best.size < 4) 0.0 else best.average()
    return when {
        best.isEmpty() -> View.NOTHING
        sky.count { it.used } >= 4 -> if (four >= 35) View.CLEAR else View.PARTLY
        four >= 25 -> View.FINDING
        else -> View.WEAK
    }
}

/** In words, for the one that was chosen. */
fun aboutSatellite(one: Satellite, known: Known?): List<String> = listOfNotNull(
    "${one.height.roundToInt()}° above the horizon, in the ${directionOf(one.direction)}",
    distanceKm(one, known)?.let { "about ${countText(it)} km away: its signal takes ${signalSeconds(it)} s to you" },
    when {
        one.used -> "strength ${one.strength.roundToInt()} dB, used for your position"
        one.heard -> "strength ${one.strength.roundToInt()} dB, not used"
        else -> "not heard: it should be there, but something is in the way"
    },
)

/** What to do to face it. */
fun turnTo(one: Satellite, aim: Aim): String {
    val turn = ((one.direction - aim.heading + 540) % 360) - 180
    return when {
        one.height > 80 -> "Straight above your head"
        turn > 15 -> "Turn right by ${turn.roundToInt()}°"
        turn < -15 -> "Turn left by ${-turn.roundToInt()}°"
        else -> "In front of you"
    }
}

/** Facts that do not change, for its own page. [today]: as "2027-01-02". */
fun factsOf(one: Satellite, known: Known?, today: String): List<Pair<String, String>> {
    val system = SkySystem.of(one.system)
    return listOfNotNull(
        known?.let { "name" to it.name },
        system?.let { "run by" to it.owner },
        known?.let { "launched" to it.launched + agesText(it.launched, today) },
        known?.model?.takeIf { it.isNotEmpty() }?.let { (if (system == SkySystem.SBAS) "sends for" else "model") to it },
        orbitKm(one, known)?.let { "height" to "${countText(it)} km above the ground" + if (it == STATIONARY_KM) ", once around in a day" else "" },
        known?.watts?.let { "sends with" to "about $it W" },
        "number" to "${one.number}: it goes to another one when this retires",
        ("story" to "Its rocket left it in a wrong orbit in 2014. It flies in a long ellipse, and is used for science.").takeIf { one.key in LOPSIDED },
    )
}

private fun agesText(launched: String, today: String): String {
    val years = (today.take(4).toIntOrNull() ?: return "") - (launched.take(4).toIntOrNull() ?: return "") - if (launched.length == 10 && today.drop(5) < launched.drop(5)) 1 else 0
    return if (years < 1) ", this last year" else ", ${countOf(years, "year")} ago"
}
