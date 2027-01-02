package uk.co.ekult.around

import android.content.Context
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A place is usual once networks of it have been known for this long: before that everything there would be new. */
private const val USUAL_MS = 24 * 3_600_000L
/** A scan without any network is taken to be where the one before was, if that is not long ago. */
private const val SAME_PLACE_MS = 15 * 60_000L

/** Something that can be known again. [times]: in how many short scans. */
@Serializable
class Met(@SerialName("f") val first: Long, @SerialName("l") val last: Long, @SerialName("n") val times: Int)

/** Something that had never been heard in a short scan, and turned up at a usual place. [kind]: null for a network. */
@Serializable
class Guest(val at: Long, val key: String, val kind: Kind?, val what: String, val name: String?)

/** What the short scans have met until [upTo]. [usual]: whether the last of them was at a usual place. */
@Serializable
class Guestbook(val upTo: Long = 0, val usual: Boolean = false, val known: Map<String, Met> = emptyMap(), val guests: List<Guest> = emptyList(), /** The last file of [OpenTape] that is in it. */ val openUpTo: Long = 0) {
    /** Newest first. */
    fun since(at: Long) = guests.filter { it.at > at }.reversed()
}

/** Makers of medical devices, which often say no more than that. */
private val MEDICAL = Regex("hearing|mobility aid|dexcom|medtronic|abbott|insulet|omnipod|tandem diabetes|roche|ypsomed|ascensia|sonova|phonak|oticon|demant|resound|signia|sivantos|widex|starkey|cochlear|resmed|omron", RegexOption.IGNORE_CASE)

/** Nothing of a body is told as news, and nothing of the user's own. */
private fun isNews(sight: Sight) = !sight.paired && sight.meaning.kind != Kind.WEARABLE &&
    listOfNotNull(sight.meaning.title, sight.meaning.maker, sight.name).none(MEDICAL::containsMatchIn)

/** By its name, and by its address if that stays. Empty for all that hides: a changed address would look like somebody new. */
private fun keysOf(sight: Sight) = if (!sight.recognisable) emptyList() else listOfNotNull(
    sight.name?.let { "n$it" },
    sight.address?.takeIf { (sight.addressKind == AddressKind.PUBLIC || sight.addressKind == AddressKind.STATIC) && !sight.meaning.changesAnyway }?.let { "b$it" },
)

private fun keysOf(point: Point) = listOfNotNull(point.ssid.takeIf { it.isNotEmpty() }?.let { "s$it" }, "w${point.bssid}")

/** The sights must not be disguised. Scans must come in the order of their time. */
fun Guestbook.with(at: Long, sights: List<Sight>, points: List<Point>, /** Heard while the app was open: it can come later than newer scans. */ open: Boolean = false): Guestbook {
    if (!open && at <= upTo) return this
    val old = points.count { point -> known["w${point.bssid}"]?.let { at - it.first >= USUAL_MS } == true }
    val usual = if (points.isEmpty()) usual && at - upTo <= SAME_PLACE_MS else old * 2 >= points.size
    val all = HashMap(known)
    val now = HashSet<String>()
    val new = ArrayList<Guest>()
    fun meet(keys: List<String>, news: Boolean, guest: (String) -> Guest) {
        if (keys.isEmpty()) return
        // One name on several addresses, or bands, is one guest.
        if (news && usual && keys.none { it in all }) new += guest(keys.first())
        for (key in keys) if (now.add(key)) all[key] = all[key].let { Met(minOf(it?.first ?: at, at), maxOf(it?.last ?: at, at), (it?.times ?: 0) + 1) }
    }
    sights.sortedByDescending { it.level }.forEach { sight -> meet(keysOf(sight), isNews(sight)) { Guest(at, it, sight.meaning.kind, sight.meaning.title, sight.name) } }
    points.sortedByDescending { it.level }.forEach { point -> meet(keysOf(point), true) { Guest(at, it, null, if (point.hidden) "Wi-Fi without a name" else "Wi-Fi network", point.ssid.ifEmpty { null }) } }
    return if (at > upTo) Guestbook(if (open) upTo else at, usual, all, guests + new, openUpTo) else Guestbook(upTo, this.usual, all, (guests + new).sortedBy { it.at }, openUpTo)
}

private const val NIGHT_BEGINS = 22
private const val NIGHT_ENDS = 7

fun isNight(at: LocalDateTime) = at.hour >= NIGHT_BEGINS || at.hour < NIGHT_ENDS
fun isNight(at: Long, zone: ZoneId = ZoneId.systemDefault()) = isNight(localAt(at, zone).toLocalDateTime())

/** A night, which belongs to the day on which it ends, or the day between two nights: what the short scans found in it. */
class Watch(val night: Boolean, val date: LocalDate, val scans: List<Long>, val fresh: List<Species>, val guests: List<Guest>) {
    val isQuiet get() = fresh.isEmpty() && guests.isEmpty()
}

private fun watchOf(at: Long, zone: ZoneId): Pair<LocalDate, Boolean> = localAt(at, zone).toLocalDateTime().let { time ->
    (if (time.hour >= NIGHT_BEGINS) time.toLocalDate().plusDays(1) else time.toLocalDate()) to isNight(time)
}

/** Newest first. Quiet ones too: that nothing came is worth knowing. [scans]: the starts of the short scans. */
fun watchesOf(album: Album, guests: List<Guest>, scans: List<Long>, zone: ZoneId = ZoneId.systemDefault()): List<Watch> {
    val fresh = album.firstByHistory.groupBy({ watchOf(it.first, zone) }, { it.second })
    val came = guests.groupBy { watchOf(it.at, zone) }
    val times = scans.groupBy { watchOf(it, zone) }
    return (fresh.keys + came.keys + times.keys).sortedWith(compareBy({ it.first }, { !it.second })).reversed().map { one ->
        Watch(one.second, one.first, times[one].orEmpty().sorted(), fresh[one].orEmpty().sortedByDescending { it.grade }, came[one].orEmpty().sortedByDescending { it.at })
    }
}

/** Kept apart from the collection, which has no names: made from the short scans, and it can be made from them again. */
object Guests {
    private val file = jsonFile<Guestbook>("guests")
    private val state = MutableStateFlow(Guestbook())
    val book: StateFlow<Guestbook> = state
    private var loaded = false
    private val filling = Mutex()

    /** The short scans that are not in it yet. */
    suspend fun fill(context: Context, snaps: List<Snap>) = filling.withLock {
        if (!loaded) {
            file.read(context)?.let { state.value = it }
            loaded = true
        }
        val new = snaps.filter { it.at > state.value.upTo && it.at != Scanner.tapeAt }.sortedBy { it.at }
        val open = OpenTape.starts(context, state.value.openUpTo)
        if (new.isEmpty() && open.isEmpty()) return@withLock
        val scans = new.fold(state.value) { book, snap ->
            val recording = History.read(context, snap.at, log = false) ?: return@fold book
            book.with(snap.at, Scanner.explain(context, recording, hide = false).sights, recording.points)
        }
        // Of these only as much as a short scan hears, or all that passes by would be a newcomer.
        val book = open.fold(scans) { before, at ->
            val text = OpenTape.logText(context, at) ?: return@fold before
            shortsIn(text.lineSequence()).fold(before) { book, from ->
                val recording = openScanOf(at, text.lineSequence(), from, from + SNAP_MS)
                book.with(recording.at, Scanner.explain(context, recording, hide = false).sights, recording.points, open = true)
            }
        }.let { Guestbook(it.upTo, it.usual, it.known, it.guests, open.lastOrNull() ?: it.openUpTo) }
        state.value = book
        file.write(context, book)
    }
}
