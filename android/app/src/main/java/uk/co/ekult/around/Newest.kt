package uk.co.ekult.around

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** The cells of one answer come one after the other at once. */
private const val TOGETHER_MS = 500L

/** What the sky and the antennas are at this moment, for the tiles of the first page: the newest of what [Senses] measure, whoever saves it. */
class Newest(private val clock: () -> Long = SystemClock::elapsedRealtime) : Lines {
    private val skyNow = MutableStateFlow<List<Satellite>>(emptyList())
    val sky: StateFlow<List<Satellite>> = skyNow
    private val cellsNow = MutableStateFlow<List<Cell>>(emptyList())
    val cells: StateFlow<List<Cell>> = cellsNow
    private val mobileNow = MutableStateFlow<Mobile?>(null)
    val mobile: StateFlow<Mobile?> = mobileNow
    private var cellAt = Long.MIN_VALUE / 2

    override fun line(vararg parts: Any?) {
        // Movement comes many times a second, and is not shown.
        when (parts[0]) {
            "s" -> skyNow.value = skyOf(textOf(parts)).distinctBy { it.key }
            "n" -> mobileNow.value = mobileOf(textOf(parts))
            "c" -> {
                val cell = cellOf(textOf(parts)) ?: return
                val now = clock()
                cellsNow.value = if (now - cellAt < TOGETHER_MS) cellsNow.value + cell else listOf(cell)
                cellAt = now
            }
        }
    }

    private fun textOf(parts: Array<out Any?>) = parts.joinToString("\t") { it?.toString().orEmpty() }

    companion object {
        val now = Newest()
    }
}
