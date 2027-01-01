package uk.co.ekult.around

import android.content.Context
import android.util.Log
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One type found in a scan. [count]: addresses, not devices. */
@Serializable
class Catch(val id: String, val sure: Boolean, val count: Int, val place: Place? = null)

/** What stays of a 10-minute scan for good: totals, and types with the place where the phone heard them best. No names, no addresses. */
@Serializable
class Haul(
    val at: Long, val length: Long, val walked: Int, val rode: Int, val addresses: Int, val points: Int,
    /** The most in 10 seconds: the fewest devices there can have been. Null if not known. */
    val most: Int?, val finds: List<Catch>, val rules: Int = RULES,
) {
    val whenText get() = Kept(at, length, addresses).whenText
}

@Serializable
class Saving(val since: Long = 0, val hauls: List<Haul> = emptyList())

fun haulOf(at: Long, around: Around) = Haul(
    at, around.at, around.route?.pace?.walked ?: 0, around.route?.pace?.rode ?: 0, around.sights.size, around.points.size, mostAtOnce(around.sights)?.second,
    around.finds.map { Catch(it.species.id, it.sure, it.sights.size + it.points.size, it.place) },
)

/** The step with the most of them, and how many. */
fun mostAtOnce(sights: List<Sight>): Pair<Int, Int>? {
    val counts = IntArray(STEPS)
    sights.forEach { sight -> sight.levels.forEachIndexed { step, level -> if (level != 0 && step < STEPS) counts[step]++ } }
    return counts.withIndex().maxByOrNull { it.value }?.takeIf { it.value > 0 }?.let { it.index to it.value }
}

/** Everything that was ever found. All of it is worked out from the scans, so that nothing can be counted twice. */
class Album(hauls: List<Haul>) {
    val hauls = hauls.sortedBy { it.at }
    private val firstSure = HashMap<String, Haul>()
    private val firstSeen = HashMap<String, Haul>()

    init {
        for (haul in this.hauls) for (one in haul.finds) {
            firstSeen.putIfAbsent(one.id, haul)
            if (one.sure) firstSure.putIfAbsent(one.id, haul)
        }
    }

    val caught = SPECIES.filter { it.id in firstSure }
    val onlySeen = SPECIES.filter { it.id in firstSeen && it.id !in firstSure }
    fun isCaught(one: Species) = one.id in firstSure
    fun isSeen(one: Species) = one.id in firstSeen
    fun firstOf(one: Species) = firstSure[one.id] ?: firstSeen[one.id]
    /** Newest first. */
    fun of(one: Species): List<Pair<Haul, Catch>> = hauls.mapNotNull { haul -> haul.finds.find { it.id == one.id }?.let { haul to it } }.reversed()

    /** Caught for the first time in this scan, the rarest last. */
    fun newIn(at: Long) = caught.filter { firstSure[it.id]?.at == at }.sortedBy { it.grade }

    /** How many types were caught after each scan. */
    val growth: List<Int> get() = this.hauls.map { haul -> firstSure.values.count { it.at <= haul.at } }

    /**
     * How many types of the list there are where the user goes, also those not caught yet: if many were met in only one scan,
     * many more are still out there (Chao's estimate, as biologists use it for species). Null with too few scans.
     */
    val outThere: Int? get() {
        val scans = hauls.size
        if (scans < 5 || caught.isEmpty()) return null
        val times = caught.map { one -> hauls.count { haul -> haul.finds.any { it.id == one.id && it.sure } } }
        val once = times.count { it == 1 }.toDouble()
        val twice = times.count { it == 2 }.toDouble()
        val more = (scans - 1.0) / scans * if (twice > 0) once * once / (2 * twice) else once * (once - 1) / 2
        return (caught.size + more).toInt().coerceAtMost(SPECIES.size)
    }
}

/** "3, one of them very rare" */
fun freshText(fresh: List<Species>): String {
    val best = fresh.maxByOrNull { it.grade } ?: return "nothing"
    val first = if (fresh.size == 1) best.name else "${fresh.size} types, such as ${best.name}"
    return if (best.grade >= Grade.RARE) "$first (${best.grade.label})" else first
}

/** Kept for good (the user's wish), unlike the scans. */
object Collection {
    private val json = Json { ignoreUnknownKeys = true }
    private val state = MutableStateFlow(Album(emptyList()))
    val album: StateFlow<Album> = state
    private var saving: Saving? = null

    private fun file(context: Context) = File(context.filesDir, "collection.json")

    @Synchronized
    fun load(context: Context): Saving = saving ?: run {
        val file = file(context)
        val read = if (!file.exists()) Saving() else runCatching { json.decodeFromString<Saving>(file.readText()) }.getOrElse {
            // Never written over: it cannot be made again from scans that are gone.
            Log.w("Around", "the collection cannot be read, and is set aside")
            file.renameTo(File(context.filesDir, "collection-${System.currentTimeMillis()}.broken"))
            Saving()
        }
        show(read)
    }

    private fun show(new: Saving): Saving {
        saving = new
        state.value = Album(new.hauls)
        return new
    }

    /** Whole or not at all. */
    private fun save(context: Context, new: Saving) {
        val temporary = File(context.filesDir, "collection.new")
        temporary.writeText(json.encodeToString(new))
        check(temporary.renameTo(file(context))) { "The collection cannot be saved." }
        show(new)
    }

    /** What is new by it. */
    @Synchronized
    fun add(context: Context, recording: Recording, around: Around): List<Species> {
        val old = load(context)
        if (recording.at < old.since) return emptyList()
        runCatching { save(context, Saving(old.since, old.hauls.filter { it.at != recording.at } + haulOf(recording.at, around))) }
            .onFailure { Log.w("Around", "the collection was not saved", it) }
        return state.value.newIn(recording.at)
    }

    /** The scans that are not in it yet, or were read with an older list. */
    suspend fun fill(context: Context, kept: List<Kept>) {
        val old = load(context)
        val known = old.hauls.filter { it.rules == RULES }.mapTo(HashSet()) { it.at }
        for (one in kept.filter { it.at >= old.since && it.at !in known && it.at != Scanner.tapeAt }.sortedBy { it.at }) {
            val recording = Recordings.read(context, one.at, log = false) ?: continue
            add(context, recording, Scanner.explain(context, recording, hide = false))
        }
    }

    /** The scans that are still there do not fill it again. */
    @Synchronized
    fun erase(context: Context) = save(context, Saving(since = System.currentTimeMillis()))
}
