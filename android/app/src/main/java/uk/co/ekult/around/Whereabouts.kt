package uk.co.ekult.around

import android.content.Context
import android.util.Log
import java.io.File
import kotlin.math.cos
import kotlin.math.hypot
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Fewer access points than this say nothing: one of them may be a phone, or ride in a bus. */
private const val FEWEST = 3
private const val STRONGEST = 12
/** If they are further apart than this, it is not known which of them are still where they were. */
private const val APART_METRES = 250
/** In our own walks it was 32 m wrong in the middle, and less than about 150 m in 9 of 10 tries. */
private const val DOUBT_METRES = 150
/** In the same place before and after, with less than this between: it was there all the time. */
private const val STAY_MS = 60 * 60_000L
/** How many steps before or after the thing itself a list of networks may have come: there is one every 35 s. */
private const val STEPS_APART = 4
/** After this a place that is not known will hardly get known any more. */
private const val SETTLED_MS = 24 * 3_600_000L

/** Where the phone was when it heard an access point best. */
@Serializable
class Beacon(@SerialName("a") val lat: Double, @SerialName("o") val lon: Double, @SerialName("l") val level: Int)

/** A good position, and when it was. */
@Serializable
class Stand(@SerialName("t") val at: Long, @SerialName("a") val lat: Double, @SerialName("o") val lon: Double)

/**
 * The networks of all scans that had GPS: with them, scans without it can be placed. Made only from the own scans, and never sent.
 * [longTo], [shortTo]: the last scans that are in it. [tried]: scans that could not be placed, and are not tried again with the same [rules].
 */
@Serializable
class WifiMap(
    val longTo: Long = 0, val shortTo: Long = 0, val beacons: Map<String, Beacon> = emptyMap(), val stands: List<Stand> = emptyList(),
    val tried: Set<Long> = emptySet(), val rules: Int = 1,
) {
    fun with(scans: List<Recording>, short: Boolean): WifiMap {
        if (scans.isEmpty()) return this
        val all = HashMap(beacons)
        val new = ArrayList(stands)
        for (scan in scans) {
            for (point in scan.points) {
                val place = placeOf(point.levels, scan.fixes) ?: continue
                if (all[point.bssid].let { it == null || point.level > it.level }) all[point.bssid] = Beacon(place.lat, place.lon, point.level)
            }
            val good = scan.fixes.filter { it.accuracy <= GOOD_METRES }
            listOfNotNull(good.minByOrNull { it.t }, good.maxByOrNull { it.t }).distinct().forEach { new += Stand(scan.at + it.t, it.lat, it.lon) }
        }
        val last = scans.maxOf { it.at }
        return WifiMap(if (short) longTo else maxOf(longTo, last), if (short) maxOf(shortTo, last) else shortTo, all, new.sortedBy { it.at }, tried, rules)
    }

    /** By the access points heard at the same time, the strongest first. Null if too few are known, or if they do not agree. */
    fun placeBy(points: List<Pair<String, Int>>): Place? {
        val known = points.sortedByDescending { it.second }.mapNotNull { beacons[it.first] }.take(STRONGEST)
        if (known.size < FEWEST) return null
        val lat = known.map { it.lat }.middle()
        val lon = known.map { it.lon }.middle()
        val apart = known.map { metres(lat, lon, it.lat, it.lon) }.middle()
        return if (apart > APART_METRES) null else Place(lat, lon, maxOf(DOUBT_METRES, (2 * apart).toInt()), about = true)
    }

    /** By the time: only if the phone was in the same place before and after. */
    fun placeBy(at: Long): Place? {
        val before = stands.lastOrNull { it.at <= at } ?: return null
        val after = stands.firstOrNull { it.at >= at } ?: return null
        if (after.at - before.at > STAY_MS || metres(before.lat, before.lon, after.lat, after.lon) > DOUBT_METRES) return null
        return Place((before.lat + after.lat) / 2, (before.lon + after.lon) / 2, DOUBT_METRES, about = true)
    }

    /** [levels]: of what was found, as in [Heard]. */
    fun placeIn(scan: Recording, levels: List<Int>): Place? {
        val step = levels.indices.filter { levels[it] != 0 }.maxByOrNull { levels[it] }
        val near = if (scan.length < 60_000 || step == null) scan.points.map { it.bssid to it.level } else scan.points.mapNotNull { point ->
            (step - STEPS_APART..step + STEPS_APART).mapNotNull { point.levels.getOrNull(it)?.takeIf { level -> level != 0 } }.maxOrNull()?.let { point.bssid to it }
        }
        return placeBy(near) ?: placeBy(scan.at + (step?.let(Route::middle) ?: (scan.length / 2)))
    }

    fun hasTried(scans: List<Long>) = WifiMap(longTo, shortTo, beacons, stands, if (rules == RULES) tried + scans else scans.toSet(), RULES)
}

private fun List<Double>.middle() = sorted().let { (it[(size - 1) / 2] + it[size / 2]) / 2 }
fun metres(lat: Double, lon: Double, toLat: Double, toLon: Double) =
    hypot((toLat - lat) * 111_320, (toLon - lon) * 111_320 * cos(Math.toRadians(lat)))

/** Gives a place to the finds that GPS did not place. */
object Whereabouts {
    private val json = Json { ignoreUnknownKeys = true }
    private val filling = Mutex()
    private var map: WifiMap? = null

    private fun file(context: Context) = File(context.filesDir, "whereabouts.json")

    /** Where a scan without GPS heard something. [levels]: as in [Heard]. */
    fun placeIn(context: Context, scan: Recording, levels: List<Int>): Place? = (map ?: read(context))?.placeIn(scan, levels)

    // One that cannot be read is made again.
    private fun read(context: Context) = file(context).takeIf { it.exists() }?.let { file -> runCatching { json.decodeFromString<WifiMap>(file.readText()) }.getOrNull() }

    suspend fun fill(context: Context) = filling.withLock {
        val old = map ?: read(context) ?: WifiMap()
        var new = old
        fun isOver(at: Long) = at != Scanner.tapeAt
        Recordings.all.value.filter { it.at > old.longTo && isOver(it.at) }.sortedBy { it.at }.chunked(5).forEach { some ->
            new = new.with(some.mapNotNull { Recordings.read(context, it.at, log = false) }, short = false)
        }
        History.all.value.filter { it.at > old.shortTo && isOver(it.at) }.sortedBy { it.at }.chunked(40).forEach { some ->
            new = new.with(some.mapNotNull { History.read(context, it.at, log = false) }, short = true)
        }
        val tried = if (new.rules == RULES) new.tried else emptySet()
        val settled = ArrayList<Long>()
        val found = HashMap<Long, Map<String, Place>>()
        for ((at, ids) in Collection.withoutPlace()) {
            if (at in tried) continue
            val scan = Recordings.read(context, at, log = false) ?: History.read(context, at, log = false)
            val around = scan?.let { Scanner.explain(context, it, hide = false) }
            if (around != null) {
                val levels = around.sights.associate { it.id to it.levels } + around.points.associate { it.bssid to it.levels }
                ids.mapNotNull { id ->
                    if (id == Crowd.ID) return@mapNotNull new.placeIn(scan, Crowd.levelsAt(crowdOf(around, emptyList()).step))?.let { id to it }
                    val find = around.finds.find { it.species.id == id } ?: return@mapNotNull null
                    val best = (find.sights + find.points).mapNotNull(levels::get).maxByOrNull { all -> all.filter { it != 0 }.maxOrNull() ?: Int.MIN_VALUE }
                    new.placeIn(scan, best.orEmpty())?.let { id to it }
                }.toMap().takeIf { it.isNotEmpty() }?.let { found[at] = it }
            }
            // Until then a later scan may still tell where this was.
            if (found[at]?.size != ids.size && System.currentTimeMillis() - at > SETTLED_MS) settled += at
        }
        if (found.isNotEmpty()) Collection.place(context, found)
        if (settled.isNotEmpty() || new.rules != RULES) new = new.hasTried(settled)
        map = new
        if (new !== old) runCatching {
            val temporary = File(context.filesDir, "whereabouts.new")
            temporary.writeText(json.encodeToString(new))
            check(temporary.renameTo(file(context)))
        }.onFailure { Log.w("Around", "the places were not saved", it) }
    }
}
