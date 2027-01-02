package uk.co.ekult.around

import android.content.Context
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val FLUSH_EVERY_MS = 60_000L
/** After a file could not be made, as on a full disk. */
private const val AGAIN_MS = 60_000L

/** A raw log that is being written. [start]: in ms since the phone started; its lines count from there. */
class Reel(val log: RawLog, val start: Long)

/** The same lines for each of them. */
class Tee(private vararg val to: Lines) : Lines {
    override fun line(vararg parts: Any?) = to.forEach { it.line(*parts) }
}

/**
 * Everything that the app measures while it is open, in files/open/<start>.log.gz: each a [RawLog] of at most 10 minutes, kept for good.
 * Bluetooth and Wi-Fi are in it only while no scan is taped, as they are in that scan then ([Scanner] decides); what a live page measures always is.
 * A file is made with its first line. Only used on the main thread, but for reading.
 */
object OpenTape : Lines {
    private val users = HashSet<String>()
    private var folder: File? = null
    private var at = 0L
    private var reel: Reel? = null
    private var flushedAt = 0L
    private var notBefore = 0L
    private var closing: Job? = null
    /** The files that are not complete yet. */
    private val busy: MutableSet<Long> = ConcurrentHashMap.newKeySet()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun folder(context: Context) = File(context.filesDir, "open").apply { mkdirs() }

    private val count = MutableStateFlow(0)
    /** Grows with each file that is complete. */
    val complete: StateFlow<Int> = count

    /** Whether the app is on screen. */
    val isOpen get() = folder != null

    /** Who measures: the screen, or a live page that may be there before it. */
    fun use(context: Context, who: String, on: Boolean) {
        if (on) users += who else users -= who
        if (users.isEmpty()) {
            folder = null
            close()
        } else if (folder == null) folder = folder(context)
    }

    /** Where to write now; null while the app is not open. */
    fun reel(): Reel? {
        val folder = folder ?: return null
        val now = SystemClock.elapsedRealtime()
        reel?.let {
            if (now - it.start < LISTEN_MS) {
                if (now - flushedAt >= FLUSH_EVERY_MS) {
                    it.log.flush()
                    flushedAt = now
                }
                return it
            }
            close()
        }
        if (now < notBefore) return null
        // Never the name of the file before.
        at = maxOf(System.currentTimeMillis(), at + 1)
        busy += at
        reel = runCatching { Reel(RawLog(File(folder, "$at$LOG"), at), now) }.onFailure {
            Log.w(TAG, "what is measured cannot be written: ${it.javaClass.simpleName}")
            busy -= at
            notBefore = now + AGAIN_MS
        }.getOrNull()
        flushedAt = now
        return reel
    }

    /** As in a [RawLog], but the time counts since the phone started. */
    override fun line(vararg parts: Any?) {
        val reel = reel() ?: return
        reel.log.line(parts[0], (parts[1] as Number).toLong() - reel.start, *parts.drop(2).toTypedArray())
    }

    private fun close() {
        val log = reel?.log ?: return
        val done = at
        val before = closing
        reel = null
        // It waits for what is still to be written.
        closing = scope.launch {
            log.close()
            busy -= done
            count.value++
            before?.join()
        }
    }

    /** What was measured until now is complete in its file; the next line begins another. */
    suspend fun cut() = withContext(Dispatchers.Main.immediate) {
        close()
        closing
    }?.join() ?: Unit

    /** The complete ones after [after], the oldest first. None that is newer than one still being written, so that the next time can begin at the last. */
    fun starts(context: Context, after: Long): List<Long> = folder(context).list().orEmpty().filter { it.endsWith(LOG) }
        .mapNotNull { it.removeSuffix(LOG).toLongOrNull() }.filter { it > after }.sorted().takeWhile { it !in busy }

    fun logText(context: Context, at: Long): String? = rawText(File(folder(context), "$at$LOG"))

    /** As a scan of 10 minutes, for the pages and the collection. */
    fun read(context: Context, at: Long): Recording? = if (!has(context, at)) null else logText(context, at)?.let { openScanOf(at, it.lineSequence()) }

    fun has(context: Context, at: Long) = File(folder(context), "$at$LOG").exists()
}

/** The letters of the lines that a [Survey] reads. */
private const val SURVEYED = "acgimns"
/** So much of a step of 10 s must be measured, or a short shake alone would count more than in a scan. */
private const val WHOLE_MS = 8_000L

/** Where the phone was, from the g lines of a raw log. */
fun fixesOf(lines: List<String>): List<Fix> = lines.filter { it.startsWith("g\t") }.mapNotNull { line ->
    val p = line.split('\t')
    if (p.size < 5) null else Fix(p[1].toLongOrNull() ?: return@mapNotNull null, p[2].toDoubleOrNull() ?: return@mapNotNull null, p[3].toDoubleOrNull() ?: return@mapNotNull null, p[4].toFloatOrNull() ?: return@mapNotNull null)
}

/**
 * As [surveyOf] a scan, but of a file of [OpenTape], which began at [at]. Movement and speed are one value for 10 s, so they count only where those are whole.
 * [scans]: when there was a scan (dates): it has the same antennas, which must not count twice.
 */
fun openSurveyOf(at: Long, lines: Sequence<String>, scans: List<LongRange>): Survey {
    val timed = lines.filter { it.length > 2 && it[1] == '\t' && it[0] in SURVEYED }
        .mapNotNull { line -> line.split('\t', limit = 3)[1].toLongOrNull()?.let { it to line } }.toList()
    fun key(time: Long, line: String) = line[0] to time.coerceAtLeast(0) / STEP_MS
    val whole = timed.filter { (_, line) -> line[0] == 'a' || line[0] == 'g' }.groupBy({ (time, line) -> key(time, line) }, { it.first })
        .filterValues { it.max() - it.min() >= WHOLE_MS }.keys
    val near = scans.filter { it.first <= at + LISTEN_MS && it.last >= at }
    val counted = timed.filter { (time, line) ->
        when (line[0]) {
            'a', 'g' -> key(time, line) in whole
            'c', 'n' -> near.none { at + time in it }
            else -> true
        }
    }.map { it.second }
    val fixes = fixesOf(timed.map { it.second })
    val survey = surveyOf(at, true, { counted.asSequence() }, often = true) { step -> placeOf(Crowd.levelsAt(step), fixes) }
    // The rest of the senses, which have no record.
    val rest = tracesOf(lines.filter { it.isNotEmpty() && it[0] !in SURVEYED }).filter { it.sense.letter !in SURVEYED }
    return survey.copy(traces = survey.traces.filter { it.sense.letter in SURVEYED } + rest)
}

/** The access points in a raw log, as a recording has them. */
fun pointsOf(lines: Sequence<String>): List<Point> {
    val about = HashMap<String, List<String>>()
    val levels = HashMap<String, IntArray>()
    for (line in lines) {
        if (line.startsWith("W\t")) line.split('\t').let { if (it.size > 10) about[it[1]] = it }
        if (!line.startsWith("w\t")) continue
        val p = line.split('\t')
        val bssid = about[p.getOrNull(2)]?.get(2) ?: continue
        val step = ((p[1].toLongOrNull() ?: continue).coerceAtLeast(0) / STEP_MS).toInt().takeIf { it < STEPS } ?: continue
        val level = p.getOrNull(3)?.toIntOrNull()?.takeIf { it != 0 } ?: continue
        levels.getOrPut(bssid) { IntArray(STEPS) }.let { if (it[step] == 0 || level > it[step]) it[step] = level }
    }
    // The last that it said about itself.
    return about.values.sortedBy { it[1].toIntOrNull() ?: 0 }.associateBy { it[2] }.mapNotNull { (bssid, p) ->
        val mine = levels[bssid] ?: return@mapNotNull null
        val elements = p.drop(11).mapNotNull { part ->
            val (id, more, hex) = part.split('/').takeIf { it.size == 3 } ?: return@mapNotNull null
            val number = id.toIntOrNull() ?: return@mapNotNull null
            runCatching { (if (number == 255) EXTENDED + (more.toIntOrNull() ?: 0) else number) to hex.unhex() }.getOrNull()
        }
        Point(p[3], bssid, mine.filter { it != 0 }.max(), p[4].toIntOrNull() ?: return@mapNotNull null, p[8].toIntOrNull()?.takeIf { it in 4..8 && it != 7 }?.let { if (it == 8) 7 else it }, p[10], elements, mine.toList())
    }
}

/** What a raw log heard from [from] to [until], in ms since its start, as a recording that begins there. */
fun openScanOf(at: Long, lines: Sequence<String>, from: Long = 0, until: Long = LISTEN_MS): Recording {
    class One(val address: String, val kind: AddressKind, val paired: Boolean, var name: String?) {
        var connectable = false
        var best = -200
        var first = -1L
        var last = 0L
        var times = 0
        var minutes = 0
        val levels = IntArray(STEPS)
        val adverts = LinkedHashMap<String, Advert>()
    }
    val devices = HashMap<String, One>()
    val adverts = HashMap<String, Advert>()
    val mine = ArrayList<String>()
    for (line in lines) {
        if (line.length < 2 || line[1] != '\t') continue
        val p = line.split('\t')
        when (line[0]) {
            'A' -> if (p.size > 4) devices[p[1]] = One(p[2], AddressKind.entries.find { it.name == p[3] } ?: continue, p[4] == "true", p.getOrNull(5)?.ifEmpty { null })
            'D' -> if (p.size > 2) runCatching { Advert(p[2].unhex()) }.getOrNull()?.let { adverts[p[1]] = it }
            'W' -> mine += line
            'b', 'w', 'g' -> {
                // A little before the start belongs to the start.
                val time = (p[1].toLongOrNull() ?: continue).coerceAtLeast(0) - from
                if (time < 0 || time >= until - from) continue
                if (line[0] != 'b') {
                    mine += (listOf(p[0], "$time") + p.drop(2)).joinToString("\t")
                    continue
                }
                val one = devices[p.getOrNull(2)] ?: continue
                val level = p.getOrNull(4)?.toIntOrNull() ?: continue
                if (one.first < 0) one.first = time
                one.last = time
                one.times++
                one.best = maxOf(one.best, level)
                one.minutes = one.minutes or (1 shl (time / 60_000).toInt().coerceIn(0, 30))
                one.connectable = one.connectable || p.getOrNull(10) == "true"
                val step = (time / STEP_MS).toInt().coerceAtMost(STEPS - 1)
                one.levels[step] = if (one.levels[step] == 0) level else maxOf(one.levels[step], level)
                val advert = adverts[p[3]] ?: continue
                advert.name?.let { one.name = it }
                one.adverts.remove(advert.shape)
                one.adverts[advert.shape] = advert
                if (one.adverts.size > MAX_SHAPES) one.adverts.remove(one.adverts.keys.first())
            }
        }
    }
    // A device that said several names of its own has one number each.
    val heard = devices.values.filter { it.times > 0 }.groupBy { it.address }.values.map { same -> same.maxBy { it.times } }
    return Recording(
        at + from, until - from,
        heard.map { Heard(it.address, it.kind, it.name, it.paired, it.connectable, it.best, it.first, it.last, it.times, it.adverts.values.toList(), emptyList(), it.minutes, it.levels.toList()) },
        pointsOf(mine.asSequence()), fixesOf(mine),
    )
}

/** What a file counts as in all that is an average: the first 30 s of every 5 minutes, as the short scans are. Only whole ones, in ms since its start. */
fun shortsIn(lines: Sequence<String>): List<Long> {
    val last = lines.filter { it.startsWith("b\t") || it.startsWith("w\t") }.mapNotNull { it.split('\t', limit = 3)[1].toLongOrNull() }.maxOrNull() ?: return emptyList()
    return (0 until LISTEN_MS step SNAP_MINUTES * 60_000L).filter { last >= it + SNAP_MS - STEP_MS }
}

/** The lines from [from] on, as long as a short scan, for a [Ledger]. */
fun ledgerLines(lines: Sequence<String>, from: Long): Sequence<String> = lines.filter { line ->
    line.length > 2 && line[0] in "xoayi" && line[1] == '\t' && line.split('\t', limit = 3)[1].toLongOrNull()?.let { it in from until from + SNAP_MS } == true
}
