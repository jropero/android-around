package uk.co.ekult.around

import android.content.Context
import android.util.Log
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Only pairs that were heard together in so many short scans, and on average with the same strength, in dB. */
private const val SCANS = 10
private const val SAME_DB = 1.5
/** Every other device must fit worse by at least this: two that stand side by side cannot be told apart. */
private const val WORSE_DB = 1.5
/** In the scan itself: another device may have got the address inside meanwhile. */
private const val CLOSE_DB = 5
/** The same for what is heard now, where the strength jumps: a device must not come and go as two. */
const val CLOSE_NOW_DB = 15

/** How often two were heard in the same scan, and the sum of the differences of their strength. */
@Serializable
class Together(val scans: Int = 0, val apart: Long = 0) {
    val mean get() = apart.toDouble() / scans
}

/**
 * Devices with AirPlay send from two addresses at once: one that stays, and one that changes but tells the device's address inside
 * its network. Which belong together is learned from many short scans. By the address inside, and then by the one that stays.
 */
@Serializable
class Twins(val upTo: Long = 0, val pairs: Map<String, Map<String, Together>> = emptyMap()) {
    /** Only the certain ones. */
    private val sure: Map<String, String> by lazy {
        pairs.mapNotNull { (inside, all) ->
            val known = all.filter { it.value.scans >= SCANS }
            val best = known.minByOrNull { it.value.mean } ?: return@mapNotNull null
            val alone = known.all { it.key == best.key || it.value.mean >= best.value.mean + WORSE_DB }
            if (best.value.mean <= SAME_DB && alone) inside to best.key else null
        }.toMap()
    }

    /** Scans must come in the order of their time. */
    fun with(at: Long, heard: List<Heard>): Twins {
        if (at <= upTo) return this
        val fixed = heard.filter(::isFixedApple)
        val inside = heard.mapNotNull { one -> one.insideAddress()?.let { it to one.level } }.groupBy({ it.first }, { it.second }).mapValues { it.value.max() }
        if (fixed.isEmpty() || inside.isEmpty()) return Twins(at, pairs)
        val new = HashMap(pairs)
        for ((address, level) in inside) {
            val mine = HashMap(new[address].orEmpty())
            for (one in fixed) mine[one.address] = (mine[one.address] ?: Together()).let { Together(it.scans + 1, it.apart + abs(one.level - level)) }
            new[address] = mine
        }
        return Twins(at, new)
    }

    /** The changing address by the one that stays, of those in this scan. */
    fun inScan(heard: List<Heard>, close: Int = CLOSE_DB): Map<String, String> {
        if (sure.isEmpty()) return emptyMap()
        val fixed = heard.filter(::isFixedApple).associateBy { it.address }
        val found = heard.mapNotNull { one ->
            val inside = one.insideAddress() ?: return@mapNotNull null
            val twin = fixed[sure[inside]]?.takeIf { abs(it.level - one.level) <= close } ?: return@mapNotNull null
            Triple(one.address, twin.address, inside)
        }
        // One device has one address inside.
        val clear = found.groupBy { it.second }.filterValues { all -> all.distinctBy { it.third }.size == 1 }.keys
        return found.filter { it.second in clear }.associate { it.first to it.second }
    }
}

private fun isFixedApple(one: Heard) = one.addressKind == AddressKind.PUBLIC && one.adverts.any { advert -> advert.makers.any { it.first == APPLE } }

private fun Heard.insideAddress(): String? = if (addressKind != AddressKind.CHANGING) null else adverts.firstNotNullOfOrNull(::insideAddressOf)

/** Those of [twins] as one, under the address that stays. */
fun List<Heard>.joined(twins: Map<String, String>): List<Heard> {
    if (twins.isEmpty()) return this
    val more = filter { it.address in twins }.groupBy { twins.getValue(it.address) }
    return filter { it.address !in twins }.map { one -> more[one.address]?.fold(one) { all, twin -> all.and(twin) } ?: one }
}

private fun Heard.and(o: Heard) = Heard(
    address, addressKind, name ?: o.name, paired || o.paired, connectable || o.connectable, maxOf(level, o.level), minOf(first, o.first), maxOf(last, o.last),
    times + o.times, adverts + o.adverts,
    // The newest are at the end.
    List(maxOf(history.size, o.history.size)) { i -> listOfNotNull(history.getOrNull(i + history.size - maxOf(history.size, o.history.size)), o.history.getOrNull(i + o.history.size - maxOf(history.size, o.history.size))).maxOrNull() },
    minutes or o.minutes,
    List(maxOf(levels.size, o.levels.size)) { i -> listOf(levels.getOrElse(i) { 0 }, o.levels.getOrElse(i) { 0 }).filter { it != 0 }.maxOrNull() ?: 0 },
    alsoChanging = true,
)

/** Kept in a file with addresses, apart from the collection: made from the short scans, and it can be made from them again. */
object TwinBook {
    private val json = Json { ignoreUnknownKeys = true }
    @Volatile private var twins: Twins? = null
    private val filling = Mutex()

    private fun file(context: Context) = File(context.filesDir, "twins.json")

    @Synchronized
    fun load(context: Context): Twins = twins ?: (
        // One that cannot be read is made again.
        file(context).takeIf { it.exists() }?.let { runCatching { json.decodeFromString<Twins>(it.readText()) }.getOrNull() } ?: Twins()
        ).also { twins = it }

    /** The short scans that are not in it yet. Before they are counted, so it does not rely on a page having the list already. */
    suspend fun fill(context: Context) = filling.withLock {
        History.load(context)
        val snaps = History.all.value
        val old = load(context)
        val new = snaps.filter { it.at > old.upTo && it.at != Scanner.tapeAt }.sortedBy { it.at }
        if (new.isEmpty()) return@withLock
        val all = new.fold(old) { book, snap -> History.read(context, snap.at, log = false)?.let { book.with(snap.at, it.heard) } ?: book }
        twins = all
        runCatching {
            val temporary = File(context.filesDir, "twins.new")
            temporary.writeText(json.encodeToString(all))
            check(temporary.renameTo(file(context)))
        }.onFailure { Log.w("Around", "the twins were not saved", it) }
    }
}
