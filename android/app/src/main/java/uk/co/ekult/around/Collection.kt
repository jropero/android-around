package uk.co.ekult.around

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable

/** One type found in a scan. [count]: addresses, not devices. */
@Serializable
data class Catch(val id: String, val sure: Boolean, val count: Int, val place: Place? = null)

/** What stays of a 10-minute scan for good: totals, and types with the place where the phone heard them best. No names, no addresses. */
@Serializable
data class Haul(
    val at: Long, val length: Long, val walked: Int, val rode: Int, val addresses: Int, val points: Int,
    /** The most in 10 seconds: the fewest devices there can have been. Null if not known. */
    val most: Int?, val finds: List<Catch>,
    /** Not [RULES] when it is missing: what equals the usual value is not written, so old ones would pass for new. */
    val rules: Int = 1, val tally: Tally? = null, val ledger: Ledger = Ledger(),
    /** Null: not looked for yet. */
    val crowd: Crowd? = null,
) {
    val whenText get() = whenText(at)
}

/** [shortUntil]: the last short scan that is in [days]; [openUntil]: the last file of [OpenTape]. */
@Serializable
data class Saving(val since: Long = 0, val hauls: List<Haul> = emptyList(), val days: List<DayTally> = emptyList(), val shortUntil: Long = 0, val openUntil: Long = 0)

fun catchesOf(around: Around) = around.finds.map { Catch(it.species.id, it.sure, it.sights.size + it.points.size, it.place) }

fun haulOf(at: Long, around: Around, tally: Tally? = null, ledger: Ledger = Ledger(), crowd: Crowd? = null) = Haul(
    at, around.at, around.route?.pace?.walked ?: 0, around.route?.pace?.rode ?: 0, around.sights.size, around.points.size, mostAtOnce(around.sights)?.second,
    catchesOf(around), RULES, tally = tally, ledger = ledger, crowd = crowd,
)

/** What a raw log adds up to, or null without one. */
private fun ledgerIn(log: String?): Ledger? = log?.let { ledgerOf(it.lineSequence()) }

/** The step with the most of them, and how many. */
fun mostAtOnce(sights: List<Sight>): Pair<Int, Int>? {
    val counts = IntArray(STEPS)
    sights.forEach { sight -> sight.levels.forEachIndexed { step, level -> if (level != 0 && step < STEPS) counts[step]++ } }
    return counts.withIndex().maxByOrNull { it.value }?.takeIf { it.value > 0 }?.let { it.index to it.value }
}

/** One time that a type was met: in a 10-minute scan, or in the short scans of a day. [scans]: in how many. */
class Meeting(val at: Long, val sure: Boolean, val count: Int, val place: Place?, val short: Boolean, val scans: Int) {
    val whenText get() = whenText(at)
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
    private val file = jsonFile<Saving>("collection", precious = true)
    private val state = MutableStateFlow(Album(emptyList()))
    val album: StateFlow<Album> = state
    private var saving: Saving? = null
    private val left = MutableStateFlow(0)
    /** Scans still to be read, after an update or a time without opening the app. */
    val reading: StateFlow<Int> = left

    @Synchronized
    fun load(context: Context): Saving = saving ?: show(file.read(context) ?: Saving())

    private fun show(new: Saving): Saving {
        saving = new
        state.value = Album(new.hauls, new.days)
        return new
    }

    /** What is shown is always what is saved. False if it could not be. */
    private fun save(context: Context, new: Saving): Boolean = file.write(context, new).also { if (it) show(new) }

    /** What is new by it. */
    @Synchronized
    fun add(context: Context, recording: Recording, around: Around, tally: Tally): List<Species> {
        val old = load(context)
        if (recording.at < old.since) return emptyList()
        val ledger = ledgerIn(Recordings.logText(context, recording.at)) ?: Ledger(scans = 1)
        save(context, old.copy(hauls = old.hauls.filter { it.at != recording.at } + haulOf(recording.at, around, tally, ledger, crowdOf(around, recording.fixes))))
        return state.value.newIn(recording.at)
    }

    /** In the order of their time. Those that are in it already are left out. */
    @Synchronized
    private fun addShort(context: Context, shorts: List<Short>) {
        val old = load(context)
        val new = shorts.filter { it.at > old.shortUntil && it.at >= old.since }
        if (new.isEmpty()) return
        save(context, old.copy(days = new.fold(old.days) { days, one -> days.with(one) }, shortUntil = new.maxOf { it.at }))
    }

    @Synchronized
    private fun addOpen(context: Context, upTo: Long, shorts: List<Short>) {
        val old = load(context)
        if (upTo > old.openUntil) save(context, old.copy(days = shorts.fold(old.days) { days, one -> days.with(one) }, openUntil = upTo))
    }

    /** All that was found while the app was open, and what it counts as in the averages. Empty if nothing was heard. */
    private suspend fun shortsOf(context: Context, at: Long): List<Short> {
        val text = OpenTape.logText(context, at) ?: return emptyList()
        val whole = openScanOf(at, text.lineSequence())
        if (whole.heard.isEmpty() && whole.points.isEmpty()) return emptyList()
        val lightest = ledgerOf(text.lineSequence().filter { it.startsWith("i\t") }).lightMax
        return shortsIn(text.lineSequence()).map { from ->
            val around = Scanner.explain(context, openScanOf(at, text.lineSequence(), from, from + SNAP_MS), hide = false)
            // Only a live page writes the state of the phone: without it nothing is known.
            val lines = ledgerLines(text.lineSequence(), from).toList()
            Short(at + from, Scanner.tally(context, around), emptyList(), if (lines.any { it[0] == 'x' }) ledgerOf(lines.asSequence()) else Ledger())
        } + Short(at, Tally(), catchesOf(Scanner.explain(context, whole, hide = false)), Ledger(lightMax = lightest), counts = false)
    }

    @Synchronized
    private fun addCrowds(context: Context, crowds: Map<Long, Crowd>) {
        val old = load(context)
        save(context, old.copy(hauls = old.hauls.map { haul -> crowds[haul.at]?.let { haul.copy(crowd = it) } ?: haul }))
    }

    private val filling = Mutex()

    /** The scans that are not in it yet, or were read with an older list. */
    suspend fun fill(context: Context, kept: List<Kept>, snaps: List<Snap>) = filling.withLock {
        var old = load(context)
        // Older days have no state and sensor counts yet: read their raw logs once while they are still there.
        runCatching {
            val byDay = snaps.groupBy { it.day.toString() }
            var changed = false
            val days = old.days.map { day ->
                if (day.ledger.scans > 0 || day.scans == 0) return@map day
                val mine = byDay[day.day].orEmpty()
                if (mine.isEmpty()) return@map day
                val ledger = mine.fold(Ledger()) { all, snap ->
                    all + (ledgerIn(History.logText(context, snap.at)) ?: Ledger(scans = 1))
                }
                changed = true
                day.copy(ledger = ledger)
            }
            val hauls = old.hauls.map { haul ->
                if (haul.ledger.scans > 0) return@map haul
                val ledger = ledgerIn(Recordings.logText(context, haul.at)) ?: return@map haul
                changed = true
                haul.copy(ledger = ledger)
            }
            if (changed) save(context, old.copy(hauls = hauls, days = days))
        }.onFailure { Log.w(TAG, "the older summaries were not added", it) }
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
                        val ledger = ledgerIn(History.logText(context, snap.at)) ?: Ledger(scans = 1)
                        Short(snap.at, Scanner.tally(context, around), catchesOf(around), ledger)
                    }.also { left.value-- }
                })
            }
            for (at in OpenTape.starts(context, maxOf(old.openUntil, old.since - 1))) addOpen(context, at, shortsOf(context, at))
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
            haul.copy(
                finds = haul.finds.map { if (it.place == null && it.id in mine) it.copy(place = mine[it.id]) else it },
                crowd = haul.crowd?.let { if (it.place == null && Crowd.ID in mine) it.copy(place = mine[Crowd.ID]) else it },
            )
        }
        val days = old.days.map { day ->
            day.copy(finds = day.finds.mapValues { (id, one) -> places[one.at]?.get(id)?.takeIf { one.place == null }?.let { one.copy(place = it) } ?: one })
        }
        save(context, old.copy(hauls = hauls, days = days))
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
                            ?.let { Scanner.explain(context, it, hide = false) }
                            ?.let { Short(snap.at, Scanner.tally(context, it), catchesOf(it)) }.also { left.value-- }
                    }
                    val open = OpenTape.starts(context, old.since - 1).filter { it <= old.openUntil && dayAt(it).toString() == day.day }.flatMap { shortsOf(context, it) }
                    putDay(context, day.readAgain(shorts + open))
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
        return save(context, old.copy(days = old.days.map { if (it.day == day.day) day else it }))
    }

    /** The scans that are still there do not fill it again. */
    @Synchronized
    fun erase(context: Context) = System.currentTimeMillis().let { now -> save(context, Saving(since = now, shortUntil = now, openUntil = now)) }
}
