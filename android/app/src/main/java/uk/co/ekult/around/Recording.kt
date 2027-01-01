package uk.co.ekult.around

import android.content.Context
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.GZIPInputStream
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

const val LISTEN_MS = 10 * 60_000L
const val KEEP_WEEKS = 8
const val KEEP_MS = KEEP_WEEKS * 7 * 24 * 3_600_000L
const val LOG = ".log.gz"
private val WHEN = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", Locale.ENGLISH)

/** All that was heard while [ListenService] ran. [at]: its start. In [heard], times count from it and the level is the strongest. */
class Recording(val at: Long, val length: Long, val heard: List<Heard>, val points: List<Point>, val fixes: List<Fix> = emptyList(), val raw: Raw? = null) {
    val kept get() = Kept(at, length, heard.size)
}

fun Recording.withLog(file: File) = Recording(at, length, heard, points, fixes, readLog(file))

/** The text of a raw log, as far as a cut-off one can be read. Null if it cannot be read at all. */
fun rawText(file: File): String? = runCatching {
    GZIPInputStream(file.inputStream()).bufferedReader().use { reader ->
        buildString {
            while (true) {
                val line = runCatching { reader.readLine() }.getOrNull() ?: break
                append(line).append('\n')
            }
        }
    }
}.getOrNull()

/** Null without one (the first scan). One that was cut off is read as far as it goes. */
private fun readLog(file: File): Raw? = runCatching {
    GZIPInputStream(file.inputStream()).bufferedReader().use { reader -> rawOf(generateSequence { runCatching { reader.readLine() }.getOrNull() }) }
}.getOrNull()

private fun whenText(at: Long): String = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(WHEN)

/** Whole minutes, at least one: a last part of a few seconds does not count. */
fun minutesIn(length: Long) = ((length + 30_000) / 60_000).toInt().coerceIn(1, (LISTEN_MS / 60_000).toInt())

/** As received, so that a better decoder can read it again. */
@Serializable
private class Saved(val at: Long, val length: Long, val devices: List<Device>, val points: List<Ap>, val fixes: List<Fix> = emptyList()) {
    @Serializable
    class Device(
        val address: String, val kind: AddressKind, val name: String? = null, val paired: Boolean = false, val connectable: Boolean = false,
        val level: Int, val first: Long, val last: Long, val times: Int, val minutes: Int, val adverts: List<String>, val levels: List<Int> = emptyList(),
    )

    @Serializable
    class Ap(
        val ssid: String, val bssid: String, val level: Int, val frequency: Int, val generation: Int? = null, val capabilities: String,
        /** Number and data. */
        val elements: List<Pair<Int, String>>, val levels: List<Int> = emptyList(), val inUse: Boolean = false,
    )
}

private val json = Json { ignoreUnknownKeys = true }

fun Recording.toText(): String = json.encodeToString(
    Saved(
        at, length,
        heard.map { Saved.Device(it.address, it.addressKind, it.name, it.paired, it.connectable, it.level, it.first, it.last, it.times, it.minutes, it.adverts.map { a -> a.bytes.hex() }, it.levels) },
        points.map { Saved.Ap(it.ssid, it.bssid, it.level, it.frequency, it.generation, it.capabilities, it.elements.map { (id, data) -> id to data.hex() }, it.levels, it.inUse) },
        fixes,
    ),
)

/** Null if it cannot be read, or is too old at [now]. */
fun recordingOf(text: String, now: Long): Recording? = runCatching {
    val saved = json.decodeFromString<Saved>(text)
    if (now - saved.at !in 0..KEEP_MS) return null
    Recording(
        saved.at, saved.length,
        saved.devices.map {
            Heard(it.address, it.kind, it.name, it.paired, it.connectable, it.level, it.first, it.last, it.times, it.adverts.map { a -> Advert(a.unhex()) }, emptyList(), it.minutes, it.levels)
        },
        saved.points.map { Point(it.ssid, it.bssid, it.level, it.frequency, it.generation, it.capabilities, it.elements.map { (id, data) -> id to data.unhex() }, it.levels, it.inUse) },
        saved.fixes,
    )
}.getOrNull()

/** What the name of a file says, so that the list does not have to read them all. */
data class Kept(val at: Long, val length: Long, val devices: Int) {
    val file get() = "$at-$length-$devices.json"
    val whenText get() = whenText(at)
    val day: LocalDate get() = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()

    companion object {
        fun of(name: String): Kept? {
            val parts = name.removeSuffix(".json").split("-").map { it.toLongOrNull() ?: return null }
            return if (parts.size == 3 && name.endsWith(".json")) Kept(parts[0], parts[1], parts[2].toInt()) else null
        }
    }
}

/** The ones to show, newest first; of one that was saved several times while it ran, the longest. */
fun keptOf(names: List<String>, now: Long): List<Kept> = names.mapNotNull(Kept::of).filter { now - it.at in 0..KEEP_MS }
    .sortedWith(compareBy({ -it.at }, { -it.length })).distinctBy { it.at }

/** The scan of another [day] that began nearest to the same time of day as [from], to compare. */
fun List<Kept>.nearestOn(day: LocalDate, from: Kept): Kept? {
    fun time(one: Kept) = Instant.ofEpochMilli(one.at).atZone(ZoneId.systemDefault()).toLocalTime().toSecondOfDay()
    return filter { it.day == day }.minByOrNull { abs(time(it) - time(from)) }
}

/** Every recording of the last [KEEP_WEEKS] weeks: a file with what the pages need, and a [RawLog] with everything. */
object Recordings {
    private val state = MutableStateFlow<List<Kept>>(emptyList())
    val all: StateFlow<List<Kept>> = state

    private fun folder(context: Context) = File(context.filesDir, "recordings").apply { mkdirs() }

    @Synchronized
    fun load(context: Context) {
        val now = System.currentTimeMillis()
        val folder = folder(context)
        // Until 31 Dec 2026 there was only one, always in the same file.
        val old = File(context.filesDir, "recording.json")
        if (old.exists()) {
            val moved = recordingOf(old.readText(), now)?.let { old.renameTo(File(folder, it.kept.file)) }
            if (moved != false) old.delete()
        }
        val kept = keptOf(folder.list().orEmpty().toList(), now)
        val names = kept.map { it.file }.toSet()
        // A log whose scan was cut off is kept too. The one being written now is never too old.
        fun isFreshLog(name: String) = name.endsWith(LOG) && name.removeSuffix(LOG).toLongOrNull()?.let { now - it in 0..KEEP_MS } == true
        folder.listFiles()?.filter { it.name !in names && !isFreshLog(it.name) }?.forEach { it.delete() }
        state.value = kept
    }

    fun openLog(context: Context, at: Long) = RawLog(File(folder(context), "$at$LOG"), at)

    fun logText(context: Context, at: Long): String? = rawText(File(folder(context), "$at$LOG"))

    /** [log]: also what its raw log adds, which takes longer. */
    fun read(context: Context, at: Long, log: Boolean = true): Recording? =
        state.value.find { it.at == at }?.let { runCatching { recordingOf(File(folder(context), it.file).readText(), System.currentTimeMillis()) }.getOrNull() }
            ?.let { if (log) it.withLog(File(folder(context), "$at$LOG")) else it }

    /** Whole or not at all: Android may stop the app in the middle. Takes the place of what was saved earlier of the same one. */
    @Synchronized
    fun save(context: Context, recording: Recording) {
        val folder = folder(context)
        val new = File(folder, "new")
        new.writeText(recording.toText())
        if (new.renameTo(File(folder, recording.kept.file))) load(context)
    }
}
