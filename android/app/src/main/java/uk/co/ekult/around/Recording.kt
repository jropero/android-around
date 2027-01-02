package uk.co.ekult.around

import android.content.Context
import android.util.Log
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

const val LISTEN_MS = 10 * 60_000L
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

/** Null if it cannot be read. */
fun recordingOf(text: String): Recording? = runCatching {
    val saved = json.decodeFromString<Saved>(text)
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
    /** Until 2 Jan 2027 they were not compressed: [pack] does it with those. */
    val plain get() = "$at-$length-$devices.json"
    val file get() = "$plain.gz"
    val whenText get() = whenText(at)
    val day: LocalDate get() = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()

    companion object {
        fun of(name: String): Kept? {
            val parts = name.removeSuffix(".gz").removeSuffix(".json").split("-").map { it.toLongOrNull() ?: return null }
            return if (parts.size == 3 && (name.endsWith(".json") || name.endsWith(".json.gz"))) Kept(parts[0], parts[1], parts[2].toInt()) else null
        }
    }
}

/** The ones to show, newest first; of one that was saved several times while it ran, the longest. */
fun keptOf(names: List<String>): List<Kept> = names.mapNotNull(Kept::of)
    .sortedWith(compareBy({ -it.at }, { -it.length })).distinctBy { it.at }

/** What may go: a save that was cut off, and what a longer save of the same scan replaced. Never a log, nor the only copy of a scan. */
fun leftOver(names: List<String>, kept: List<Kept>): List<String> = names.filter { name -> name == "new" || Kept.of(name)?.let { it !in kept } == true }

private fun unzipped(file: File): ByteArray = GZIPInputStream(file.inputStream()).use { it.readBytes() }

/** Null if it cannot be read. While [pack] works, either file can be the one that is there. */
fun savedText(folder: File, kept: Kept): String? = sequenceOf(kept.file, kept.plain, kept.file).firstNotNullOfOrNull { name ->
    runCatching { File(folder, name).let { if (name == kept.plain) it.readBytes() else unzipped(it) }.decodeToString() }.getOrNull()
}

/** Written to the disk, and only then in its place. */
private fun zip(folder: File, name: String, data: ByteArray, isGood: (File) -> Boolean = { true }): Boolean {
    val new = File(folder, "new")
    new.outputStream().use { out ->
        GZIPOutputStream(out).run { write(data); finish() }
        out.fd.sync()
    }
    return isGood(new) && new.renameTo(File(folder, name))
}

/** Compresses one that is not yet. The old file goes only when the new one, read again, has every byte of it. */
fun pack(folder: File, name: String): Boolean {
    val old = File(folder, name)
    val kept = Kept.of(name)?.takeIf { it.plain == name } ?: return false
    val data = old.readBytes()
    val packed = File(folder, kept.file)
    fun isSame(file: File) = runCatching { unzipped(file).contentEquals(data) }.getOrDefault(false)
    val done = if (packed.exists()) isSame(packed) else zip(folder, kept.file, data, ::isSame)
    return done && old.delete()
}

/** The scan of another [day] that began nearest to the same time of day as [from], to compare. */
fun List<Kept>.nearestOn(day: LocalDate, from: Kept): Kept? {
    fun time(one: Kept) = Instant.ofEpochMilli(one.at).atZone(ZoneId.systemDefault()).toLocalTime().toSecondOfDay()
    return filter { it.day == day }.minByOrNull { abs(time(it) - time(from)) }
}

/** Every recording, kept until the app is removed: a file with what the pages need, and a [RawLog] with everything. */
object Recordings {
    private val state = MutableStateFlow<List<Kept>>(emptyList())
    val all: StateFlow<List<Kept>> = state

    private fun folder(context: Context) = File(context.filesDir, "recordings").apply { mkdirs() }

    @Synchronized
    fun load(context: Context) {
        val folder = folder(context)
        // Until 31 Dec 2026 there was only one, always in the same file.
        val old = File(context.filesDir, "recording.json")
        if (old.exists()) {
            val moved = recordingOf(old.readText())?.let { old.renameTo(File(folder, it.kept.plain)) }
            if (moved != false) old.delete()
        }
        val names = folder.list().orEmpty().toList()
        val kept = keptOf(names)
        leftOver(names, kept).forEach { File(folder, it).delete() }
        state.value = kept
    }

    /** One at a time, so that a scan that is being saved does not wait for all. */
    fun packAll(context: Context) {
        val folder = folder(context)
        val done = folder.list().orEmpty().filter { Kept.of(it)?.plain == it }.sorted().map { name ->
            synchronized(this) { runCatching { pack(folder, name) }.onFailure { Log.w("Around", "a scan was not compressed", it) }.getOrDefault(false) }
        }
        if (done.isNotEmpty()) Log.i("Around", "compressed ${done.count { it }} of ${done.size} scans")
    }

    fun openLog(context: Context, at: Long) = RawLog(File(folder(context), "$at$LOG"), at)

    fun logText(context: Context, at: Long): String? = rawText(File(folder(context), "$at$LOG"))

    /** [log]: also what its raw log adds, which takes longer. */
    fun read(context: Context, at: Long, log: Boolean = true): Recording? =
        state.value.find { it.at == at }?.let { savedText(folder(context), it)?.let(::recordingOf) }
            ?.let { if (log) it.withLog(File(folder(context), "$at$LOG")) else it }

    /** Whole or not at all: Android may stop the app in the middle. Takes the place of what was saved earlier of the same one. */
    @Synchronized
    fun save(context: Context, recording: Recording) {
        val folder = folder(context)
        if (zip(folder, recording.kept.file, recording.toText().encodeToByteArray())) load(context)
    }
}
