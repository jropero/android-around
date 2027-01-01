package uk.co.ekult.around

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Blocks with number 255 have a second number: kept as this plus it. In scans until 1 Jan 2027 it is missing (255 only). */
const val EXTENDED = 256

private const val HE = EXTENDED + 35
private const val LINKS = EXTENDED + 107
private const val CISCO_NAME = 133

/** Blocks with names that somebody gave. */
val NAMING = setOf(0, CISCO_NAME)

private fun Point.block(number: Int, size: Int) = elements.firstOrNull { it.first == number && it.second.size >= size }?.second

val Point.channel: Int? get() = when (frequency) {
    2484 -> 14
    in 2400..2483 -> (frequency - 2407) / 5
    in 4900..5924 -> (frequency - 5000) / 5
    in 5925..7125 -> (frequency - 5950) / 5
    else -> null
}

/** From where to where it sends, in MHz. Null if its beacon is not known, as it may be with the network in use. */
fun rangeOf(point: Point): IntRange? {
    if (point.elements.isEmpty()) return null
    fun around(centre: Int, width: Int) = centre - width / 2..centre + width / 2
    val wide = point.block(192, 3)
    if (wide != null && point.frequency > 4900 && wide[0].toInt() != 0) {
        val (first, second) = wide.at(1)!! to wide.at(2)!!
        return when {
            wide[0].toInt() == 2 -> around(5000 + first * 5, 160)
            second != 0 && abs(first - second) == 8 -> around(5000 + second * 5, 160)
            else -> around(5000 + first * 5, 80)
        }
    }
    val both = point.block(61, 2)?.at(1) ?: 0
    if (both and 4 != 0) when (both and 3) {
        1 -> return around(point.frequency + 10, 40)
        3 -> return around(point.frequency - 10, 40)
    }
    return around(point.frequency, 20)
}

/** How many antennas it can use at once for one device. */
private fun streamsOf(point: Point): Int {
    // Two bits for each stream; 3 means that it has none.
    fun count(map: Int) = (0..7).count { map shr (2 * it) and 3 != 3 }
    return maxOf(
        point.block(45, 7)?.let { ht -> (3..6).count { ht[it].toInt() != 0 } } ?: 0,
        point.block(191, 6)?.let { count(it.short(4)) } ?: 0,
        point.block(HE, 19)?.let { count(it.short(17)) } ?: 0,
    )
}

/** Mbit/s for one stream at best, by generation and width. */
private val SPEEDS = mapOf(
    4 to mapOf(20 to 72.2, 40 to 150.0),
    5 to mapOf(20 to 86.7, 40 to 200.0, 80 to 433.3, 160 to 866.7),
    6 to mapOf(20 to 143.4, 40 to 286.8, 80 to 600.5, 160 to 1201.0),
    7 to mapOf(20 to 172.1, 40 to 344.1, 80 to 720.6, 160 to 1441.2),
)

/** On paper, in Mbit/s. */
fun speedOf(point: Point): Int? {
    val width = rangeOf(point)?.let { it.last - it.first } ?: return null
    return SPEEDS[point.generation]?.get(width)?.let { (it * streamsOf(point)).roundToInt() }?.takeIf { it > 0 }
}

/** In dBm. Many fill in 0 or nonsense: only what is usual for Wi-Fi counts. */
fun powerOf(point: Point): Int? = point.block(35, 2)?.get(0)?.toInt()?.takeIf { it in 1..36 }

/** The address that the bands of a Wi-Fi 7 box have in common. */
fun linkOf(point: Point): String? = point.block(LINKS, 9)?.takeIf { it[0].toInt() and 7 == 0 }?.copyOfRange(3, 9)?.hex()

/** One channel of a box. Without metres: worked out from the power, a router at home was "100 to 3162 m" away. */
class Air(val band: String, val channel: Int?, val width: Int?, val others: Int?, val speed: Int?, val power: Int?) {
    val text get() = listOfNotNull(
        band, channel?.let { "ch $it" }, width?.let { "$it MHz" },
        others?.let { if (it == 0) "alone" else if (it == 1) "1 other" else "$it others" },
        speed?.let { "$it Mbit/s" }, power?.let { "sends $it dBm" },
    ).joinToString(" · ")
}

/** [all]: the boxes among which to count who shares a channel, or null if they were not heard at the same place. */
fun airsOf(router: Router, all: List<Router>?): List<Air> = router.points.groupBy { it.frequency }.toSortedMap().values.map { same ->
    val range = same.firstNotNullOfOrNull(::rangeOf)
    Air(
        same.first().band, same.first().channel, range?.let { it.last - it.first },
        if (range == null || all == null) null else all.count { other ->
            other.id != router.id && other.points.any { point -> rangeOf(point)?.let { it.first < range.last && range.first < it.last } == true }
        },
        same.mapNotNull(::speedOf).maxOrNull(), same.mapNotNull(::powerOf).maxOrNull(),
    )
}

/** Something a box says about itself: for a list, and explained. */
data class Note(val short: String, val about: String)

fun notesOf(router: Router): List<Note> {
    val points = router.points.filter { it.elements.isNotEmpty() }
    if (points.isEmpty()) return emptyList()
    val shields = points.map(::shieldOf)
    val wps = points.mapNotNull(::wpsOf)
    return listOfNotNull(
        when {
            shields.any { it == Shield.NONE } -> Note("can be kicked off", "Anybody near can send false messages that throw devices off this network, or off one of its networks. It does not protect against that (802.11w).")
            shields.any { it == Shield.SOME } -> Note("kick-proof if the device can", "False messages that throw devices off the network do not work on devices that know the protection against them (802.11w). Older ones are still open to it.")
            else -> Note("kick-proof", "False messages cannot throw devices off this network (802.11w is required).")
        },
        Note("old encryption allowed", "It still accepts TKIP, WEP or the first WPA, for old devices. They are weak and slow.").takeIf { points.any(::isOldAllowed) },
        when {
            wps.isEmpty() -> null
            wps.any { it[0x1041]?.at(0) == 1 } -> Note("pairing open now", "Somebody pressed the button for easy pairing (WPS): for about two minutes a device can join without the password.")
            else -> Note("WPS", "Easy pairing: devices can join with a button or a number instead of the password. The way with the number has been broken on many routers.")
        },
        Note("suggests better points", "It can tell a device to move to another access point that suits it better (802.11v).").takeIf { points.any { (it.block(127, 3)?.at(2) ?: 0) and 8 != 0 } },
        Note("fast handover", "Devices can move between its access points without logging in from the start (802.11r): good for calls while walking.").takeIf { points.any { it.block(54, 3) != null } },
        Note("bands linked (Wi-Fi 7)", "A device can use several of its bands at the same time. The box says itself which ones belong together.").takeIf { points.any { linkOf(it) != null } },
        points.firstNotNullOfOrNull(::pointName)?.let { Note("called $it", "The name that its owner gave to the access point, often a room or a floor.") },
    ) + moreNotes(points)
}

private enum class Shield { NONE, SOME, ALWAYS }

/** What the network says about encryption: the group's, those for each device, and the bits at the end. */
private class Rsn(val ciphers: List<String>, val abilities: Int)

private fun rsnOf(point: Point): Rsn? {
    val data = point.block(48, 8) ?: return null
    val pairs = data.short(6)
    val logins = 8 + pairs * 4
    if (logins + 2 > data.size) return null
    val end = logins + 2 + data.short(logins) * 4
    val ciphers = listOf(2) + (0 until pairs).map { 8 + it * 4 }
    return Rsn(ciphers.map { data.copyOfRange(it, it + 4).hex() }, if (end + 2 <= data.size) data.short(end) else 0)
}

private fun shieldOf(point: Point): Shield {
    val abilities = rsnOf(point)?.abilities ?: 0
    return if (abilities and 0x40 != 0) Shield.ALWAYS else if (abilities and 0x80 != 0) Shield.SOME else Shield.NONE
}

private val OLD_CIPHERS = setOf("000fac01", "000fac02", "000fac05")
private val OLD_WPA = "0050f201".unhex()

private fun isOldAllowed(point: Point) = guardOf(point.capabilities) == Guard.OLD ||
    point.elements.any { (id, data) -> id == 221 && data.size >= 4 && data.copyOf(4).contentEquals(OLD_WPA) } ||
    rsnOf(point)?.ciphers.orEmpty().any { it in OLD_CIPHERS }

/** Only Cisco's way, which others use too: 16 letters after 10 bytes. */
private fun pointName(point: Point) = point.block(CISCO_NAME, 26)?.copyOfRange(10, 26)?.decodeToString()?.trim('\u0000', ' ')
    ?.takeIf { name -> name.isNotEmpty() && name.all { it in ' '..'~' } }

/** In short, for a list: how many are connected, what it is, how strongly it is heard. */
fun factsOf(router: Router): List<String> = listOfNotNull(
    "this phone".takeIf { router.inUse },
    router.devices?.let { "$it connected" },
    router.points.mapNotNull { it.generation }.maxOrNull()?.let { "Wi-Fi $it" },
    router.box?.title,
    router.points.firstNotNullOfOrNull(::countryOf)?.let { Locale.of("", it).getDisplayCountry(Locale.ENGLISH) },
    "${router.nearest.level} dBm",
    "${router.hidden} hidden".takeIf { router.hidden > 0 && router.names.isNotEmpty() },
)

private val PASSPOINT = "506f9a10".unhex()
private val ACCESS = mapOf(1 to "private, with access for guests", 2 to "public, to be paid", 3 to "public and free", 4 to "for somebody's own devices", 5 to "only for emergencies")
private val PLACES = mapOf(
    1 to "a place where people meet", 2 to "offices", 3 to "a school or university", 4 to "a factory", 5 to "a hospital or another institution",
    6 to "a shop", 7 to "a home", 8 to "a store for goods", 9 to "a technical building", 10 to "a vehicle", 11 to "outdoors",
)

/** For which people and place it says it is (802.11u). Most leave it empty. */
private fun purposeOf(point: Point): String? {
    val data = point.block(107, 1) ?: return null
    return listOfNotNull(ACCESS[data.at(0)!! and 15], if (data.size == 3 || data.size == 9) PLACES[data.at(1)] else null).joinToString(", ").ifEmpty { null }
}

/** Whether it lists a neighbour on 6 GHz, which is usually itself: the phone cannot hear that band. */
private fun tellsOfSix(point: Point): Boolean {
    val data = point.block(201, 4) ?: return false
    var at = 0
    while (at + 4 <= data.size) {
        if (data.at(at + 2) in 131..137) return true
        at += 4 + ((data.at(at)!! shr 4) + 1) * data.at(at + 1)!!
    }
    return false
}

/** The less urgent part of [notesOf]. */
private fun moreNotes(points: List<Point>) = listOfNotNull(
    Note("knows its neighbours", "It can give a device a list of other access points, so that it finds the next one sooner (802.11k).").takeIf { points.any { (it.block(70, 1)?.at(0) ?: 0) and 2 != 0 } },
    Note("lets devices sleep", "Devices can agree with it when to wake up, which saves their battery (Wi-Fi 6, TWT).").takeIf { points.any { (it.block(HE, 1)?.at(0) ?: 0) and 4 != 0 } },
    Note("slowed by an old device", "A very old device (802.11b) is connected or near, and everybody has to take care of it. That costs speed on 2.4 GHz.").takeIf { points.any { (it.block(42, 1)?.at(0) ?: 0) and 3 != 0 } },
    Note("tells of 6 GHz", "It lists an access point on 6 GHz, probably its own. This phone cannot hear that band.").takeIf { points.any(::tellsOfSix) },
    Note("login by itself (Passpoint)", "Phones with the right contract join without being asked, as with mobile providers.").takeIf { points.any { p -> p.elements.any { (id, data) -> id == 221 && data.size >= 4 && data.copyOf(4).contentEquals(PASSPOINT) } } },
    points.firstNotNullOfOrNull(::purposeOf)?.let { Note("says: $it", "What its owner has set about the kind of network and the place (802.11u). It may be wrong.") },
)

private val BLOCKS = mapOf(
    0 to "name", 1 to "speeds", 3 to "channel", 5 to "who has data waiting", 7 to "country and its limits", 11 to "how busy it is", 32 to "power limit", 35 to "sending power",
    42 to "old devices", 45 to "abilities of Wi-Fi 4", 48 to "protection", 50 to "more speeds", 54 to "fast handover", 59 to "channels it can use", 61 to "channel, Wi-Fi 4", 70 to "help with neighbours",
    74 to "rules for shared channels", 107 to "kind of network and place", 108 to "offers of providers", 127 to "more abilities", CISCO_NAME to "name of the access point", 191 to "abilities of Wi-Fi 5",
    192 to "channel, Wi-Fi 5", 195 to "power allowed", 201 to "other access points", 221 to "of a maker", HE to "abilities of Wi-Fi 6", EXTENDED + 36 to "channel, Wi-Fi 6",
    EXTENDED + 38 to "turns when many send", EXTENDED + 39 to "sharing with neighbours", EXTENDED + 106 to "channel, Wi-Fi 7", LINKS to "linked bands", EXTENDED + 108 to "abilities of Wi-Fi 7",
)

/** The number of a block and what it is about, if known. */
fun blockName(number: Int) = listOfNotNull(if (number >= EXTENDED) "255/${number - EXTENDED}" else "$number", BLOCKS[number]).joinToString(" ")
