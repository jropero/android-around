package uk.co.ekult.around

import java.time.LocalDate

/** What a tile of the first page says for a few seconds, before it turns to the next: two short lines at most. */
data class Face(val text: String, val strong: Boolean = false)

private const val NEW_MS = 30_000L
/** Before, everything is new. */
private const val SETTLED_MS = 60_000L

/** There is no room for a long title. */
private val Sight.short get() = name ?: radarNameOf(this)

private fun List<Sight>.names(most: Int = 2) = map { it.short }.distinct().let { all -> all.take(most).joinToString() + if (all.size > most) "…" else "" }

/** The devices of this moment: the nearest, who turned up, and how many say a name. */
fun aroundFaces(around: Around): List<Face> {
    val sights = around.sights
    if (sights.isEmpty()) return listOf(Face("listening…"))
    val near = sights.sortedByDescending { it.level }
    val new = if (around.at - around.since < SETTLED_MS) emptyList() else near.filter { around.at - it.first < NEW_MS }
    val rare = near.mapNotNull { sight -> around.rare[sight.id] }.filter { it.grade >= Grade.RARE }.maxByOrNull { it.grade }
    return listOfNotNull(
        rare?.let { Face("${it.grade.label}: ${it.name}", strong = true) },
        Face("nearest: ${near.names()}"),
        new.takeIf { it.isNotEmpty() }?.let { Face("just turned up: ${it.names()}") },
        Face("${countText(sights.count { it.name != null })} say their name, ${countText(sights.count { !it.recognisable })} hide who they are"),
    )
}

/** [routers]: the boxes of [around]. */
fun wifiFaces(around: Around, routers: List<Router>): List<Face> {
    if (around.wifiAt == null) return listOf(Face("listening…"))
    if (routers.isEmpty()) return listOf(Face("none heard now"))
    val open = routers.count { it.guard == Guard.OPEN }
    val busiest = byUse(routers).firstOrNull { it.use != null }
    return listOfNotNull(
        routers.mapNotNull { it.devices }.takeIf { it.isNotEmpty() }?.let { Face("${countText(it.sum())} devices connected to them") },
        routers.find { it.inUse }?.let { own -> Face("yours: ${own.names.firstOrNull() ?: "no name"}" + (own.devices?.let { ", ${countOf(it, "device")}" } ?: "")) },
        busiest?.let { Face("fullest: ${it.names.firstOrNull() ?: "no name"}, ${it.use}%") },
        Face(if (open == 0) "all protected" else "$open without a password"),
    )
}

fun tagFaces(around: Around): List<Face> {
    val tags = around.sights.filter { it.meaning.airTag }
    val away = tags.count { it.meaning.kind == Kind.LOST }
    val near = tags.size - away
    return listOfNotNull(
        Face("$away away from ${if (away == 1) "its owner" else "their owners"}", strong = true).takeIf { away > 0 },
        Face("$near probable, with the owner near").takeIf { near > 0 },
        tags.maxByOrNull { it.level }?.let { Face("the nearest: ${it.nearness}") },
        Face("none heard now").takeIf { tags.isEmpty() },
    )
}

/** Of one [Group] of kinds: its nearest ones, each for a while. */
fun groupFaces(sights: List<Sight>): List<Face> = if (sights.isEmpty()) listOf(Face("none now")) else
    (sights.filter { it.meaning.kind == Kind.DRONE }.map { Face(it.short, strong = true) } + sights.sortedByDescending { it.level }.map { Face(it.short) }).distinctBy { it.text }.take(3)

fun recordFace(record: Record): Face = record.feat.let { feat ->
    Face("${feat.label}: ${amountOf(record.value)}" + if (feat.unit in feat.label) "" else " ${feat.unit}")
}

/** The types that were caught last, the newest first. */
fun Album.latest(most: Int = 6): List<Species> = caught.sortedByDescending { caughtAt(it) }.take(most)

/** The tiles of the kinds: two, three and two. */
val KIND_ROWS = listOf(listOf(Group.APPLE, Group.CARRIED), listOf(Group.SCREENS, Group.AWAY, Group.THINGS), listOf(Group.FINDABLE, Group.QUIET))

/** How high each of [KIND_ROWS] is, and how wide its tiles are, as parts of 1: the more there are, the larger, but each can still be read. */
fun kindSizes(counts: Map<Group, Int>): List<Pair<Float, List<Float>>> {
    fun parts(numbers: List<Int>, least: Float): List<Float> {
        val all = numbers.sum()
        val rest = 1 - least * numbers.size
        return numbers.map { least + rest * if (all == 0) 1f / numbers.size else it.toFloat() / all }
    }
    val rows = KIND_ROWS.map { row -> row.map { counts[it] ?: 0 } }
    return parts(rows.map { it.sum() }, 0.24f).zip(rows.map { parts(it, if (it.size > 2) 0.25f else 0.3f) })
}

/** Android also lists those that should be there but are not heard: they never count as heard. */
fun skyFaces(sky: List<Satellite>): List<Face> {
    if (sky.isEmpty()) return listOf(Face("looking up…"))
    val used = sky.count { it.used }
    val systems = sky.filter { it.heard }.groupingBy { it.system }.eachCount().entries.sortedByDescending { it.value }
    return listOfNotNull(
        Face(viewOf(sky).says), Face("$used used for your place").takeIf { used > 0 }, Face("of ${sky.size} above you"),
        systems.takeIf { it.isNotEmpty() }?.let { all -> Face(all.take(2).joinToString { "${it.value} ${it.key}" }) },
    )
}

fun antennaFaces(cells: List<Cell>, mobile: Mobile?, known: List<Antenna>): List<Face> {
    val cell = cells.find { it.serving } ?: return listOf(Face(if (cells.isEmpty()) "asking…" else "none serves you now"))
    return listOfNotNull(
        cell.power?.let { Face("${powerText(it)} signal") }, Face("${cell.operator} ${cell.air()}".trim()), mobile?.reach?.let { Face(it.label) },
        (cells.size - 1).takeIf { it > 0 }?.let { Face("$it ${if (it == 1) "other" else "others"} heard") },
        if (known.isEmpty()) null else if (metOf(cell, known) == null) Face("new to you", strong = true) else Face("you met it before"),
    )
}

/** Of five bars, as [powerText] tells it. */
fun powerBars(power: Int) = when {
    power >= -85 -> 5
    power >= -95 -> 4
    power >= -105 -> 3
    power >= -115 -> 2
    else -> 1
}

/** [kinds]: of the devices by what the pages call them; the one that calls most says what it calls. */
fun talkFaces(talk: Talk?, kinds: Map<String, Kind>): List<Face> {
    if (talk == null || talk.talkers.isEmpty()) return listOf(Face("listening…"))
    val loudest = talk.talkers.mapNotNull { one -> kinds[one.id]?.let { it to one.times.size } }.groupBy({ it.first }, { it.second }).maxByOrNull { it.value.sum() }?.key
    return listOfNotNull(
        Face("from ${countOf(talk.talkers.size, "device")}"), loudest?.let { Face("“${it.call}”") }, Face("${talk.repeated} % say nothing new"),
    )
}

/** What the day brought so far. [metres]: while it listened, in each hour. */
class Today(val metres: List<Int>, val fresh: Int, val most: Int, val listened: Long)

fun todayOf(day: LocalDate, album: Album, short: List<Snap>): Today {
    val hauls = album.hauls.filter { dayAt(it.at) == day }
    return Today(
        hauls.groupBy { localAt(it.at).hour }.mapValues { (_, all) -> all.sumOf { it.walked + it.rode } }.let { all -> List(24) { all[it] ?: 0 } },
        album.caught.count { one -> album.caughtAt(one)?.let(::dayAt) == day },
        maxOf(hauls.maxOfOrNull { it.crowd?.devices ?: 0 } ?: 0, short.maxOfOrNull { it.devices } ?: 0),
        hauls.sumOf { it.length } + short.sumOf { it.length },
    )
}

fun todayFaces(today: Today): List<Face> = listOfNotNull(
    Face(countOf(today.fresh, "new type"), strong = today.fresh > 0), Face("most at once: ${countOf(today.most, "device")}").takeIf { today.most > 0 },
    Face("${longSpan(today.listened)} of listening").takeIf { today.listened > 0 },
)
