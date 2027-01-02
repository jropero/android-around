package uk.co.ekult.around

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

/** Less than this between two scans is only the change from one to the next. */
private const val REST_MS = 30_000L

/**
 * A walk: a chain of usual scans. [parts]: their starts. [metres]: of those that are finished. [seen]: when it was last moving.
 * [end]: null while it goes on.
 */
@Serializable
data class Walk(val at: Long, val parts: List<Long> = emptyList(), val metres: Int = 0, val seen: Long = at, val end: Long? = null, /** Begun because the phone left its Wi-Fi ([Leaving]). */ val byItself: Boolean = false) {
    fun isForgotten(now: Long) = now - seen !in 0..WALK_ENDS_MS
}

/** Its scans that are there, the first one first. */
fun Walk.scans(kept: List<Kept>) = parts.toHashSet().let { mine -> kept.filter { it.at in mine }.sortedBy { it.at } }

/** How long each rest between the scans was. */
fun restsOf(scans: List<Kept>): List<Long> = scans.zipWithNext { one, next -> next.at - one.at - one.length }.filter { it >= REST_MS }

/** The scan after the one that began at [at], if it belongs to the same walk. */
fun List<Walk>.after(at: Long, kept: List<Kept>): Kept? = find { at in it.parts }?.scans(kept)?.firstOrNull { it.at > at }

fun paceOf(hauls: List<Haul>) = Pace(hauls.sumOf { it.walked }, hauls.sumOf { it.rode }, 0)

/** Which scans belong to which walk, in one file. The scans themselves are in [Recordings], as all others. */
object Walks {
    private val file = jsonFile<List<Walk>>("walks", precious = true)
    private val state = MutableStateFlow<List<Walk>>(emptyList())
    val all: StateFlow<List<Walk>> = state
    private var loaded = false

    @Synchronized
    fun load(context: Context): List<Walk> {
        if (!loaded) {
            file.read(context)?.let { state.value = it }
            loaded = true
        }
        return state.value
    }

    /** The one that goes on. */
    fun current(context: Context) = load(context).lastOrNull { it.end == null }

    /** Takes the place of what was known of the same one. */
    @Synchronized
    fun put(context: Context, walk: Walk) {
        val all = (load(context).filter { it.at != walk.at } + walk).sortedBy { it.at }
        state.value = all
        file.write(context, all)
    }
}
