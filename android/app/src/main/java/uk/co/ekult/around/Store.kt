package uk.co.ekult.around

import android.content.Context
import android.util.Log
import java.io.File
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer

/** Of everything that the app writes to Android's log. */
const val TAG = "Around"

/** What equals its default is not written: so a default must never change its meaning (see [Haul.rules]). */
val json = Json { ignoreUnknownKeys = true }

/**
 * Something that is kept whole in one file of the app.
 * [precious]: it cannot be made again from the scans, so a file that cannot be read is set aside and never written over.
 */
class JsonFile<T>(private val name: String, private val precious: Boolean, private val serializer: KSerializer<T>) {
    /** Null if there is none, or if it cannot be read. */
    fun read(context: Context): T? = read(context.filesDir)
    fun write(context: Context, value: T): Boolean = write(context.filesDir, value)

    fun read(folder: File): T? {
        val file = File(folder, "$name.json")
        if (!file.exists()) return null
        return runCatching { json.decodeFromString(serializer, file.readText()) }.onFailure {
            Log.w(TAG, "$name cannot be read" + if (precious) ", and is set aside" else "")
            if (precious) file.renameTo(File(folder, "$name-${System.currentTimeMillis()}.broken"))
        }.getOrNull()
    }

    /** Whole or not at all: Android may stop the app in the middle. False if it was not saved. */
    fun write(folder: File, value: T): Boolean = runCatching {
        val new = File(folder, "$name.new")
        new.writeText(json.encodeToString(serializer, value))
        check(new.renameTo(File(folder, "$name.json")))
    }.onFailure { Log.w(TAG, "$name was not saved", it) }.isSuccess
}

inline fun <reified T> jsonFile(name: String, precious: Boolean = false) = JsonFile(name, precious, serializer<T>())

/** A scan of either kind, or what was heard while the app was open. [log]: also what its raw log adds, which takes longer. */
fun readScan(context: Context, at: Long, log: Boolean = true): Recording? = Recordings.read(context, at, log) ?: History.read(context, at, log) ?: OpenTape.read(context, at)
