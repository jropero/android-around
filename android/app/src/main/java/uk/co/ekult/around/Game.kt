package uk.co.ekult.around

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.random.Random

/** Only for what the thing is, never for how near or how often it was heard. */
val Grade.points get() = when (this) {
    Grade.COMMON -> 10
    Grade.UNCOMMON -> 25
    Grade.RARE -> 60
    Grade.VERY_RARE -> 150
    Grade.LEGENDARY -> 400
}

fun pointsOf(types: List<Species>) = types.sumOf { it.grade.points }

/** [from]: the points it begins at. */
enum class Rank(val label: String, val from: Int) {
    BEGINNER("beginner", 0), LISTENER("listener", 150), SCOUT("scout", 500), TRACKER("tracker", 1000), RANGER("ranger", 1800),
    EXPERT("expert", 2800), MASTER("master", 4000), GRAND_MASTER("grand master", 5500);

    val next get() = entries.getOrNull(ordinal + 1)

    companion object {
        fun of(points: Int) = entries.last { points >= it.from }
    }
}

// The wanted

/** Where to be for these: places open to everybody. Only types with one are ever wanted, so that nobody is sent to homes or after people. */
private val WHERE = mapOf(
    "surfacehub" to "office districts and trade fairs",
    "casambi" to "shops, museums and hotels",
    "gym" to "the street past a fitness centre",
    "powermeter" to "roads that cyclists like",
    "bikeparts" to "bicycle stands at a station",
    "wahoo" to "roads that cyclists like",
    "scooter" to "stations and squares",
    "tesla" to "car parks and fast chargers",
    "vw" to "any large car park",
    "porsche" to "car parks of hotels and city centres",
    "harley" to "mountain passes and motorcycle dealers",
    "carwifi" to "a busy crossing",
    "easee" to "garages with chargers",
    "truma" to "camp sites and motorway services",
    "victron" to "harbours and camp sites",
    "salto" to "office buildings and hotels",
    "assa" to "office buildings and town halls",
    "dormakaba" to "office buildings and airports",
    "zebra" to "supermarkets and parcel shops",
    "beaconnet" to "museums, airports and shopping centres",
    "hygiene" to "motorway services and restaurants",
    "wilo" to "large buildings",
    "grundfos" to "large buildings and swimming pools",
    "hilti" to "the street past a building site",
    "milwaukee" to "the street past a building site",
    "testo" to "supermarkets and cold stores",
    "flir" to "industrial areas",
    "traffic" to "large crossings and tunnels",
    "wifi7" to "electronics shops and new offices",
    "owe" to "cafes, airports and town halls",
    "wep" to "old industrial areas and small shops",
    "oldwifi" to "old industrial areas and small shops",
    "photocamera" to "viewpoints and old towns",
    "pokemon" to "parks and squares on a weekend",
    "lime" to "stations and squares",
    "smartcar" to "car parks and fast chargers",
    "ebike" to "bicycle stands at a station",
    "trackunit" to "the street past a building site",
    "sumup" to "markets and small shops",
    "sunmi" to "restaurants and takeaways",
    "hager" to "new office and apartment blocks",
    "niko" to "office buildings and schools",
    "carel" to "supermarkets and server rooms",
    "daikin" to "office buildings and hotels",
    "talento" to "shopping streets in the evening",
    "yealink" to "office buildings",
)

fun whereOf(one: Species) = WHERE[one.id]

/** [caught]: when, if in time. */
class Wanted(val species: Species, val caught: Long?)

private const val WANTED = 3
private const val DAY_MS = 24 * 3_600_000L

private fun mondayOf(at: Long, zone: ZoneId): LocalDate =
    Instant.ofEpochMilli(at).atZone(zone).toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

/** Three types for the week of [now], the same until Sunday. First one that was only seen before: it lacks just a sign. */
fun wantedAt(now: Long, album: Album, zone: ZoneId = ZoneId.systemDefault()): List<Wanted> {
    val monday = mondayOf(now, zone)
    val start = monday.atStartOfDay(zone).toInstant().toEpochMilli()
    val end = monday.plusWeeks(1).atStartOfDay(zone).toInstant().toEpochMilli()
    // What the first day of all finds is no answer to a search.
    val from = maxOf(start, (album.since ?: now) + DAY_MS)
    val open = SPECIES.filter { it.id in WHERE && it.grade < Grade.LEGENDARY && (album.caughtAt(it)?.let { at -> at >= from } ?: true) }.shuffled(Random(monday.toEpochDay()))
    val almost = open.firstOrNull { album.metBefore(it, from) }
    return (listOfNotNull(almost) + open.filter { it != almost }).take(WANTED).map { Wanted(it, album.caughtAt(it)?.takeIf { at -> at < end }) }
}

// The medals

/** [have] of [goal], and [at] which moment it was won; null if not yet. */
class Medal(val name: String, val about: String, val have: Int, val goal: Int, val at: Long?, val unit: String = "")

/** All of them, worked out from the collection: nothing about them is saved. */
fun medalsOf(album: Album, outings: List<Outing>, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<Medal> = buildList {
    val first = album.caught.mapNotNull { one -> album.caughtAt(one)?.let { it to one } }.sortedBy { it.first }
    fun once(name: String, about: String, at: Long?) = add(Medal(name, about, if (at == null) 0 else 1, 1, at))

    listOf(Grade.RARE, Grade.VERY_RARE, Grade.LEGENDARY).forEach { grade ->
        once("first ${grade.label}", "Catch something ${grade.label}.", first.firstOrNull { it.second.grade == grade }?.first)
    }
    listOf(25, 50, 75, 100).forEach { add(Medal("$it types", "Catch $it types of the list.", first.size, it, first.getOrNull(it - 1)?.first)) }

    val sets = Family.entries.map { family -> family to SPECIES.filter { it.family == family } }
    val whole = sets.mapNotNull { (_, all) -> all.map { album.caughtAt(it) ?: return@mapNotNull null }.max() }.minOrNull()
    val (family, members) = sets.minBy { (_, all) -> all.count { !album.isCaught(it) } }
    add(Medal("a whole set", "Catch every type of one set. The nearest to it: ${family.label}.", members.count(album::isCaught), members.size, whole))

    val walks = outings.filter { it.trip == Trip.WALK }
    add(Medal("rich walk", "Catch 10 new types in one walk.", walks.maxOfOrNull { it.fresh.size } ?: 0, 10, walks.filter { it.fresh.size >= 10 }.minOfOrNull { it.at }))
    once("on the list", "Catch a wanted type in its week.", wantedCaught(album, now, zone))
    once("by itself", "A short scan catches a new type while you do nothing.", album.firstByHistory.minOfOrNull { it.first })
    once("night shift", "A short scan catches a new type between 22:00 and 7:00.", album.firstByHistory.map { it.first }.filter { isNight(it, zone) }.minOrNull())

    listOf(5, 25, 100).forEach { km ->
        var metres = 0
        val at = album.hauls.firstOrNull { metres += it.walked; metres >= km * 1000 }?.at
        add(Medal("$km km", "Walk $km km while it listens.", album.hauls.sumOf { it.walked } / 1000, km, at, "km"))
    }
    add(Medal("in the crowd", "Hear 1,000 addresses in one 10-minute scan.", album.hauls.maxOfOrNull { it.addresses } ?: 0, 1000, album.hauls.firstOrNull { it.addresses >= 1000 }?.at))
    once("far from everybody", "Hear 5 addresses or fewer in a whole 10-minute scan.", album.hauls.firstOrNull { it.length >= LISTEN_MS * 9 / 10 && it.addresses <= 5 }?.at)
    once("living fossil", "Find a network that still uses WEP, broken since 2001.", speciesOf("wep")?.let(album::caughtAt))
}

/** The first time that a wanted type was caught in its week. */
private fun wantedCaught(album: Album, now: Long, zone: ZoneId): Long? {
    var monday = mondayOf(album.since ?: return null, zone)
    while (true) {
        val at = monday.atStartOfDay(zone).toInstant().toEpochMilli()
        if (at > now) return null
        wantedAt(at, album, zone).mapNotNull { it.caught }.minOrNull()?.let { return it }
        monday = monday.plusWeeks(1)
    }
}
