package uk.co.ekult.around

import java.util.Locale

/** One access point as received. [elements]: the blocks of its beacon, by number. */
data class Point(
    val ssid: String,
    val bssid: String,
    val level: Int,
    val frequency: Int,
    /** Of Wi-Fi: 4 is 802.11n, 6 is ax… as people say it. Null if older or unknown. */
    val generation: Int?,
    val capabilities: String,
    val elements: List<Pair<Int, ByteArray>> = emptyList(),
    /** Only in a recording, as in [Heard]. */
    val levels: List<Int> = emptyList(),
    /** The phone uses it. Not kept in a recording. */
    val inUse: Boolean = false,
) {
    val hidden get() = ssid.isEmpty()
    val band get() = when (frequency) {
        in 2400..2500 -> "2.4 GHz"
        in 4900..5924 -> "5 GHz"
        in 5925..7125 -> "6 GHz"
        else -> "$frequency MHz"
    }
}

enum class Guard(val label: String, val about: String, val weak: Boolean = false) {
    OPEN("no password", "Anybody can join, and what is sent is not encrypted by the network: others near it can read whatever the apps do not encrypt themselves.", weak = true),
    OPEN_ENCRYPTED("no password, but encrypted", "Anybody can join, but others cannot read along."),
    OLD("old protection", "WEP or the first WPA: both can be broken with common tools.", weak = true),
    PASSWORD("password", "WPA2: fine with a long password."),
    NEW_PASSWORD("password, newest kind", "WPA3: the password cannot be guessed from what is heard outside."),
    PERSONAL("each user has an own login", "As in companies, universities or with mobile providers."),
}

fun guardOf(capabilities: String): Guard = when {
    "EAP" in capabilities -> Guard.PERSONAL
    "OWE_TRANSITION" in capabilities -> Guard.OPEN
    "OWE" in capabilities -> Guard.OPEN_ENCRYPTED
    "SAE" in capabilities -> Guard.NEW_PASSWORD
    "WPA2" in capabilities || "RSN" in capabilities -> Guard.PASSWORD
    "WPA" in capabilities || "WEP" in capabilities -> Guard.OLD
    else -> Guard.OPEN
}

/** Anybody can join. Whether a page asks for something after that cannot be heard. */
val Point.isOpen get() = guardOf(capabilities).let { it == Guard.OPEN || it == Guard.OPEN_ENCRYPTED }

/** What the box tells about itself to help with pairing (WPS). */
data class Box(val maker: String?, val model: String?, val number: String?, val name: String?) {
    /** To search for: without its number, which can tell which one it is. */
    val makerAndModel get() = listOfNotNull(maker, model).distinct().joinToString(" ").ifEmpty { null }

    /** Many leave the fields filled with nothing useful. */
    val title get() = listOfNotNull(maker, model, number.takeIf { it != model }).distinct().joinToString(" ").ifEmpty { null }
}

private val WPS = "0050f204".unhex()
private val EMPTY = setOf("", "0", "1", "123456", "none", "unknown", "null", "n/a")

/** What it says for easy pairing (WPS), by number. Null if it does not offer it. */
fun wpsOf(point: Point): Map<Int, ByteArray>? {
    val data = point.elements.firstOrNull { (id, bytes) -> id == 221 && bytes.size > 4 && bytes.copyOf(4).contentEquals(WPS) }?.second ?: return null
    val parts = HashMap<Int, ByteArray>()
    var at = 4
    while (at + 4 <= data.size) {
        val length = data.high(at + 2)
        if (at + 4 + length > data.size) break
        parts[data.high(at)] = data.copyOfRange(at + 4, at + 4 + length)
        at += 4 + length
    }
    return parts
}

fun boxOf(point: Point): Box? {
    val parts = wpsOf(point) ?: return null
    fun text(number: Int) = parts[number]?.decodeToString()?.trim('\u0000', ' ')?.takeIf { it.lowercase() !in EMPTY }
    return Box(text(0x1021), text(0x1023), text(0x1024), text(0x1011)).takeIf { it != Box(null, null, null, null) }
}

/** How many devices are connected, and how much of the time the channel is taken (percent). */
data class Load(val devices: Int, val busy: Int) {
    val traffic get() = if (busy < 30) Traffic.FREE else if (busy <= 60) Traffic.BUSY else Traffic.CROWDED
}

/** How it feels to share a channel that is in use so much: usual rules of thumb, not a standard. */
enum class Traffic(val label: String, val about: String) {
    FREE("free", "Plenty of room."),
    BUSY("busy", "Normal, and usually fine."),
    CROWDED("crowded", "It can get slow, with delays in calls and games."),
}

fun loadOf(point: Point): Load? = point.elements.firstOrNull { it.first == 11 && it.second.size >= 3 }?.second
    ?.let(::loadOf)

/** From the block itself. */
fun loadOf(block: ByteArray) = Load(block.short(0), block.at(2)!! * 100 / 255)

fun countryOf(point: Point): String? = point.elements.firstOrNull { it.first == 7 && it.second.size >= 2 }?.second
    ?.copyOf(2)?.decodeToString()?.takeIf { code -> code.all { it in 'A'..'Z' } }

private val COUNTRIES = Locale.getISOCountries().toSet()

/** In words. Some boxes say something that is no country. */
fun countryName(code: String): String = when (code) {
    in COUNTRIES, "EU" -> Locale.of("", code).getDisplayCountry(Locale.ENGLISH)
    else -> "no real country ($code)"
}

/** What is probably one box: it sends each of its networks, on each band, as if it were another. */
class Router(val points: List<Point>) {
    val nearest = points.maxBy { it.level }
    val names = points.sortedByDescending { it.level }.map { it.ssid }.filter { it.isNotEmpty() }.distinct()
    val guard = points.map { guardOf(it.capabilities) }.minBy { it.ordinal }
    val box = points.firstNotNullOfOrNull(::boxOf)
    val hidden = points.count { it.hidden }
    val inUse = points.any { it.inUse }

    /** By network, without counting one twice that several points of the box report. */
    val devices = points.mapNotNull { loadOf(it)?.devices }.takeIf { it.isNotEmpty() }?.sum()
    /** The band and how much its channel is in use, for each channel that tells it. */
    val channels = points.sortedBy { it.frequency }.groupBy { it.frequency }.values
        .mapNotNull { same -> same.mapNotNull(::loadOf).maxByOrNull { it.busy }?.let { same.first().band to it } }
    /** The same with one for each band: the busiest of its channels. */
    val bands = channels.groupBy { it.first }.map { (band, same) -> band to same.map { it.second }.maxBy { it.busy } }
    /** Percent, of its busiest channel. Null if it does not tell. */
    val use = bands.maxOfOrNull { it.second.busy }
    val id = nearest.bssid
}

/** The most used channel first, those that do not tell it last; the nearest first among equals. */
fun byUse(routers: List<Router>) = routers.sortedWith(compareBy({ -(it.use ?: -1) }, { -it.nearest.level }))

/** Addresses of one box are neighbours: the middle is the same, the end close, and the first byte may differ. Wi-Fi 7 says it itself. */
fun routersOf(points: List<Point>): List<Router> {
    class Parsed(val point: Point, val middle: String, val end: Int)
    val near = points.mapNotNull { p ->
        val bytes = p.bssid.split(":")
        if (bytes.size == 6) Parsed(p, bytes.subList(1, 5).joinToString("").lowercase(), bytes[5].toInt(16)) else null
    }.groupBy { it.middle }.values.flatMap { same ->
        val groups = ArrayList<MutableList<Parsed>>()
        for (one in same.sortedBy { it.end }) {
            val last = groups.lastOrNull()
            if (last != null && one.end - last.first().end < 16) last += one else groups += mutableListOf(one)
        }
        groups
    }.map { group -> group.map { it.point } }
    val boxes = ArrayList<List<Point>>()
    for (group in near) {
        val links = group.mapNotNullTo(HashSet(), ::linkOf)
        val same = if (links.isEmpty()) emptyList() else boxes.filter { box -> box.any { linkOf(it) in links } }
        boxes -= same.toSet()
        boxes += same.flatten() + group
    }
    return boxes.map(::Router).sortedByDescending { it.nearest.level }
}

/** The boxes of the network this phone is connected to: also others with its name, such as repeaters. Not known in a recording. */
fun ownOf(points: List<Point>): List<Router> {
    val used = points.filter { it.inUse }
    val names = used.mapNotNullTo(HashSet()) { it.ssid.ifEmpty { null } }
    return routersOf(points).filter { box -> box.inUse || box.names.any { it in names } }
}

private fun ByteArray.high(at: Int) = (at(at)!! shl 8) or at(at + 1)!!
