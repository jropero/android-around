package uk.co.ekult.around

import android.content.Context
import java.io.File
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** The short scans of every 5 minutes, apart from the 10-minute ones. Each has two files, as those. */
object History {
    private val state = MutableStateFlow<List<Snap>>(emptyList())
    val all: StateFlow<List<Snap>> = state
    private val switch = MutableStateFlow(false)
    val on: StateFlow<Boolean> = switch

    private fun prefs(context: Context) = context.getSharedPreferences("history", Context.MODE_PRIVATE)
    private fun folder(context: Context) = File(context.filesDir, "history").apply { mkdirs() }
    private fun log(context: Context, at: Long) = File(folder(context), "$at$LOG")

    fun isOn(context: Context) = prefs(context).getBoolean("on", false).also { switch.value = it }

    fun set(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("on", on).apply()
        switch.value = on
    }

    @Synchronized
    fun load(context: Context) {
        val now = System.currentTimeMillis()
        val (fresh, old) = folder(context).listFiles().orEmpty().partition { file -> file.name.takeWhile { it.isDigit() }.toLongOrNull()?.let { now - it in 0..KEEP_MS } == true }
        old.forEach { it.delete() }
        state.value = fresh.mapNotNull { Snap.of(it.name) }.sortedBy { it.at }
    }

    fun openLog(context: Context, at: Long) = RawLog(log(context, at), at)
    fun dropLog(context: Context, at: Long) = log(context, at).delete()
    fun logText(context: Context, at: Long): String? = rawText(log(context, at))

    fun read(context: Context, at: Long, log: Boolean = true): Recording? = state.value.find { it.at == at }?.let { snap ->
        runCatching { recordingOf(GZIPInputStream(File(folder(context), snap.file).inputStream()).bufferedReader().use { it.readText() }, System.currentTimeMillis()) }.getOrNull()
            ?.let { if (log) it.withLog(log(context, at)) else it }
    }

    /** Whole or not at all. */
    @Synchronized
    fun save(context: Context, snap: Snap, recording: Recording) {
        val new = File(folder(context), "new")
        GZIPOutputStream(new.outputStream()).bufferedWriter().use { it.write(recording.toText()) }
        if (new.renameTo(File(folder(context), snap.file))) state.value = (state.value.filter { it.at != snap.at } + snap).sortedBy { it.at }
    }
}
