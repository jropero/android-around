package uk.co.ekult.around

import android.content.Context
import android.util.Log
import java.io.File
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    val most: Int?, val finds: List<Catch>,
    /** Not [RULES] when it is missing: what equals the usual value is not written, so old ones would pass for new. */
    val rules: Int = 1, val tally: Tally? = null, val ledger: Ledger = Ledger(),
    /** Null: not looked for yet. */
    val crowd: Crowd? = null,
) {
    val whenText get() = Kept(at, length, addresses).whenText
}

/** [shortUntil]: the last short scan that is in [days]. */
@Serializable
class Saving(val since: Long = 0, val hauls: List<Haul> = emptyList(), val days: List<DayTally> = emptyList(), val shortUntil: Long = 0)

fun catchesOf(around: Around) = around.finds.map { Catch(it.species.id, it.sure, it.sights.size + it.points.size, it.place) }

fun haulOf(at: Long, around: Around, tally: Tally? = null, ledger: Ledger = Ledger(), crowd: Crowd? = null) = Haul(
    at, around.at, around.route?.pace?.walked ?: 0, around.route?.pace?.rode ?: 0, around.sights.size, around.points.size, mostAtOnce(around.sights)?.second,
    catchesOf(around), RULES, tally = tally, ledger = ledger, crowd = crowd,
)

private fun withLedger(day: DayTally, ledger: Ledger) = DayTally(day.day, day.scans, day.sum, day.hours, day.finds, ledger, day.rules)
private fun withLedger(haul: Haul, ledger: Ledger) = Haul(haul.at, haul.length, haul.walked, haul.rode, haul.addresses, haul.points, haul.most, haul.finds, haul.rules, haul.tally, ledger, haul.crowd)
private fun withCrowd(haul: Haul, crowd: Crowd) = Haul(haul.at, haul.length, haul.walked, haul.rode, haul.addresses, haul.points, haul.most, haul.finds, haul.rules, haul.tally, haul.ledger, crowd)

/** The step with the most of them, and how many. */
fun mostAtOnce(sights: List<Sight>): Pair<Int, Int>? {
    val counts = IntArray(STEPS)
    sights.forEach { sight -> sight.levels.forEachIndexed { step, level -> if (level != 0 && step < STEPS) counts[step]++ } }
    return counts.withIndex().maxByOrNull { it.value }?.takeIf { it.value > 0 }?.let { it.index to it.value }
}

/** One time that a type was met: in a 10-minute scan, or in the short scans of a day. [scans]: in how many. */
class Meeting(val at: Long, val sure: Boolean, val count: Int, val place: Place?, val short: Boolean, val scans: Int) {
    val whenText get() = Kept(at, 0, 0).whenText
}

/** Everything that was ever found. All of it is worked out from the scans, so that nothing can be counted twice. */
class Album(hauls: List<Haul>, val days: List<DayTally> = emptyList()) {
    val hauls = hauls.sortedBy { it.at }
    /** Those whose fullest moment is known, the fullest first. */
    val busiest = hauls.filter { (it.crowd?.devices ?: 0) > 0 }.sortedWith(compareBy({ -it.crowd!!.devices }, { it.at }))
    private val meetings: Map<String, List<Meeting>> = buildList {
        hauls.forEach { haul -> haul.finds.forEach { add(it.id to Meeting(haul.at, it.sure, it.count, it.place, short = false, scans = 1)) } }
        days.forEach { day -> day.finds.forEach { (id, it) -> add(id to Meeting(it.at, it.sure, it.count, it.place, short = true, scans = it.scans)) } }
    }.groupBy({ it.first }, { it.second }).mapValues { (_, all) -> all.sortedBy { it.at } }
    private val firstSure = meetings.mapNotNull { (id, all) -> all.find { it.sure }?.let { id to it } }.toMap()

    val caught = SPECIES.filter { it.id in firstSure }
    val onlySeen = SPECIES.filter { it.id in meetings && it.id !in firstSure }
    fun isCaught(one: Species) = one.id in firstSure
    fun isSeen(one: Species) = one.id in meetings
    fun firstOf(one: Species) = firstSure[one.id] ?: meetings[one.id]?.first()
    /** The start of the scan that made it certain. */
    fun caughtAt(one: Species): Long? = firstSure[one.id]?.at
    fun metBefore(one: Species, at: Long) = meetings[one.id]?.any { it.at < at } == true
    /** When anything was met for the first time. */
    val since: Long? = meetings.values.minOfOrNull { it.first().at }
    /** What the short scans caught before any other did, and when. */
    val firstByHistory: List<Pair<Long, Species>> = caught.mapNotNull { one -> firstSure[one.id]?.takeIf { it.short }?.let { it.at to one } }
    /** Newest first. */
    fun of(one: Species): List<Meeting> = meetings[one.id].orEmpty().reversed()

    /** All the 10-minute scans, and all the short ones, added up. */
    val long by lazy { this.hauls.mapNotNull { it.tally }.fold(Tally(), Tally::plus) }
    val short by lazy { days.fold(Tally()) { all, day -> all + day.sum } }
    val shortScans = days.sumOf { it.scans }

    /** Caught for the first time in this scan, the rarest last. */
    fun newIn(at: Long) = caught.filter { firstSure[it.id]?.at == at }.sortedBy { it.grade }

    /** How many types were caught after each 10-minute scan. */
    val growth: List<Int> get() = this.hauls.map { haul -> firstSure.values.count { it.at <= haul.at } }

    /**
     * How many types of the list there are where the user goes, also those not caught yet: if many were met in only one scan,
     * many more are still out there (Chao's estimate, as biologists use it for species). Only from the 10-minute scans, as the short
     * ones are mostly at the same places. Null with too few.
     */
    val outThere: Int? get() {
        val scans = hauls.size
        val times = SPECIES.map { one -> meetings[one.id].orEmpty().count { it.sure && !it.short } }.filter { it > 0 }
        if (scans < 5 || times.isEmpty()) return null
        val once = times.count { it == 1 }.toDouble()
        val twice = times.count { it == 2 }.toDouble()
        val more = (scans - 1.0) / scans * if (twice > 0) once * once / (2 * twice) else once * (once - 1) / 2
        return maxOf(caught.size, (times.size + more).toInt()).coerceAtMost(SPECIES.size)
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
    private val left = MutableStateFlow(0)
    /** Scans still to be read, after an update or a time without opening the app. */
    val reading: StateFlow<Int> = left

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
        state.value = Album(new.hauls, new.days)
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
    fun add(context: Context, recording: Recording, around: Around, tally: Tally): List<Species> {
        val old = load(context)
        if (recording.at < old.since) return emptyList()
        val ledger = Recordings.logText(context, recording.at)?.let { ledgerOf(it.lineSequence()) } ?: Ledger(scans = 1)
        runCatching { save(context, Saving(old.since, old.hauls.filter { it.at != recording.at } + haulOf(recording.at, around, tally, ledger, crowdOf(around, recording.fixes)), old.days, old.shortUntil)) }
            .onFailure { Log.w("Around", "the collection was not saved", it) }
        return state.value.newIn(recording.at)
    }

    /** In the order of their time. Those that are in it already are left out. */
    @Synchronized
    private fun addShort(context: Context, shorts: List<Short>) {
        val old = load(context)
        val new = shorts.filter { it.at > old.shortUntil && it.at >= old.since }
        if (new.isEmpty()) return
        runCatching { save(context, Saving(old.since, old.hauls, new.fold(old.days) { days, one -> days.with(one) }, new.maxOf { it.at })) }
            .onFailure { Log.w("Around", "the collection was not saved", it) }
    }

    @Synchronized
    private fun addCrowds(context: Context, crowds: Map<Long, Crowd>) {
        val old = load(context)
        runCatching { save(context, Saving(old.since, old.hauls.map { haul -> crowds[haul.at]?.let { withCrowd(haul, it) } ?: haul }, old.days, old.shortUntil)) }
            .onFailure { Log.w("Around", "the busiest moments were not saved", it) }
    }

    private val filling = Mutex()

    /** The scans that are not in it yet, or were read with an older list. */
    suspend fun fill(context: Context, kept: List<Kept>, snaps: List<Snap>) = filling.withLock {
        var old = load(context)
        // Older days have no state and sensor counts yet: read their raw logs once while they are still there.
        runCatching {
            val byDay = snaps.groupBy { Instant.ofEpochMilli(it.at).atZone(ZoneId.systemDefault()).toLocalDate().toString() }
            var changed = false
            val days = old.days.map { day ->
                if (day.ledger.scans > 0 || day.scans == 0) return@map day
                val mine = byDay[day.day].orEmpty()
                if (mine.isEmpty()) return@map day
                val ledger = mine.fold(Ledger()) { all, snap ->
                    all + (History.logText(context, snap.at)?.let { ledgerOf(it.lineSequence()) } ?: Ledger(scans = 1))
                }
                changed = true
                withLedger(day, ledger)
            }
            val hauls = old.hauls.map { haul ->
                if (haul.ledger.scans > 0) return@map haul
                val ledger = Recordings.logText(context, haul.at)?.let { ledgerOf(it.lineSequence()) } ?: return@map haul
                changed = true
                withLedger(haul, ledger)
            }
            if (changed) save(context, Saving(old.since, hauls, days, old.shortUntil))
        }.onFailure { Log.w("Around", "the older summaries were not added", it) }
        old = saving ?: old
        val known = old.hauls.filter { it.rules == RULES && it.tally != null }.mapTo(HashSet()) { it.at }
        val long = kept.filter { it.at >= old.since && it.at !in known && it.at != Scanner.tapeAt }.sortedBy { it.at }
        val short = snaps.filter { it.at > old.shortUntil && it.at >= old.since && it.at != Scanner.tapeAt }.sortedBy { it.at }
        left.value = long.size + short.size
        try {
            for (one in long) {
                Recordings.read(context, one.at, log = false)?.let { recording ->
                    val around = Scanner.explain(context, recording, hide = false)
                    add(context, recording, around, Scanner.tally(context, around))
                }
                left.value--
            }
            // Those that came in before their fullest moment was looked for.
            val there = kept.mapTo(HashSet()) { it.at }
            val crowds = load(context).hauls.filter { it.crowd == null && it.at in there && it.at != Scanner.tapeAt }.associate { haul ->
                haul.at to (Recordings.read(context, haul.at, log = false)?.let { crowdOf(Scanner.explain(context, it, hide = false), it.fixes) } ?: Crowd(0, 0))
            }
            if (crowds.isNotEmpty()) addCrowds(context, crowds)
            short.chunked(40).forEach { some ->
                addShort(context, some.mapNotNull { snap ->
                    History.read(context, snap.at, log = false)?.let { recording ->
                        val around = Scanner.explain(context, recording, hide = false)
                        val ledger = History.logText(context, snap.at)?.let { ledgerOf(it.lineSequence()) } ?: Ledger(scans = 1)
                        Short(snap.at, Scanner.tally(context, around), catchesOf(around), ledger)
                    }.also { left.value-- }
                })
            }
        } finally {
            left.value = 0
        }
    }

    /** The types that no scan placed, by the start of the scan that heard them. */
    fun withoutPlace(): Map<Long, List<String>> = state.value.let { album ->
        (album.hauls.flatMap { haul -> haul.finds.filter { it.place == null }.map { haul.at to it.id } } +
            album.busiest.filter { it.crowd!!.place == null }.map { it.at to Crowd.ID } +
            album.days.flatMap { day -> day.finds.filter { it.value.place == null }.map { (id, one) -> one.at to id } }).groupBy({ it.first }, { it.second })
    }

    /** [places]: by the start of the scan and the type. One that was measured stays. */
    @Synchronized
    fun place(context: Context, places: Map<Long, Map<String, Place>>) {
        val old = load(context)
        val hauls = old.hauls.map { haul ->
            val mine = places[haul.at] ?: return@map haul
            Haul(
                haul.at, haul.length, haul.walked, haul.rode, haul.addresses, haul.points, haul.most,
                haul.finds.map { if (it.place == null && it.id in mine) Catch(it.id, it.sure, it.count, mine[it.id]) else it }, haul.rules, haul.tally, haul.ledger,
                haul.crowd?.let { if (it.place == null && Crowd.ID in mine) it.at(mine[Crowd.ID]) else it },
            )
        }
        val days = old.days.map { day ->
            DayTally(
                day.day, day.scans, day.sum, day.hours,
                day.finds.mapValues { (id, one) -> places[one.at]?.get(id)?.takeIf { one.place == null }?.let { DayCatch(one.at, one.sure, one.scans, one.count, it) } ?: one }, day.ledger, day.rules,
            )
        }
        runCatching { save(context, Saving(old.since, hauls, days, old.shortUntil)) }.onFailure { Log.w("Around", "the places were not saved", it) }
    }

    /**
     * The days whose short scans were read with older rules, the newest first. Each is saved by itself, so that it can stop at any time
     * and go on later, and new scans do not have to wait for all of them.
     */
    suspend fun readDaysAgain(context: Context) {
        while (true) {
            val more = filling.withLock {
                val old = load(context)
                val day = old.days.lastOrNull { it.rules < RULES } ?: return@withLock false
                val mine = History.all.value.filter { it.day.toString() == day.day && it.at in old.since..old.shortUntil }
                left.value = mine.size
                try {
                    val shorts = mine.mapNotNull { snap ->
                        History.read(context, snap.at, log = false)
                            ?.let { Short(snap.at, Tally(), catchesOf(Scanner.explain(context, it, hide = false))) }.also { left.value-- }
                    }
                    putDay(context, day.readAgain(shorts))
                } finally {
                    left.value = 0
                }
            }
            if (!more) return
        }
    }

    /** False if it could not be saved. */
    @Synchronized
    private fun putDay(context: Context, day: DayTally): Boolean {
        val old = load(context)
        return runCatching { save(context, Saving(old.since, old.hauls, old.days.map { if (it.day == day.day) day else it }, old.shortUntil)) }
            .onFailure { Log.w("Around", "the day was not read again", it) }.isSuccess
    }

    /** The scans that are still there do not fill it again. */
    @Synchronized
    fun erase(context: Context) = System.currentTimeMillis().let { now -> save(context, Saving(since = now, shortUntil = now)) }
}
