package uk.co.ekult.around

import android.content.Context
import android.util.Log
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.Serializable

const val TENS = 24 * 6

/** A whole day from everything that was saved of it: for each [Sense] the most in every 10 minutes that has any, by their number since midnight. */
@Serializable
data class WholeDay(val most: Map<String, Map<Int, Double>> = emptyMap()) {
    /** The same scan may come again, so only the higher one stays. */
    operator fun plus(o: WholeDay) = WholeDay((most.keys + o.most.keys).associateWith { sense ->
        val all = HashMap(most[sense].orEmpty())
        o.most[sense].orEmpty().forEach { (ten, value) -> all.merge(ten, value, ::maxOf) }
        all
    })

    fun of(sense: Sense): List<Double?> = most[sense.name].orEmpty().let { mine -> List(TENS) { mine[it] } }

    companion object {
        fun clock(ten: Int) = "%d:%02d".format(ten / 6, ten % 6 * 10)
    }
}

/** What a scan that began [at] adds to its day, or to two around midnight. */
fun wholeDaysOf(at: Long, traces: List<Trace>, zone: ZoneId = ZoneId.systemDefault()): Map<LocalDate, WholeDay> {
    val days = HashMap<LocalDate, HashMap<String, HashMap<Int, Double>>>()
    for (trace in traces) trace.steps.forEachIndexed { step, value ->
        if (value == null) return@forEachIndexed
        val time = localAt(at + step * STEP_MS, zone)
        days.getOrPut(time.toLocalDate()) { HashMap() }.getOrPut(trace.sense.name) { HashMap() }
            .merge(time.hour * 6 + time.minute / 10, Math.round(value * 10) / 10.0, ::maxOf)
    }
    return days.mapValues { WholeDay(it.value) }
}

/** A file for each day in files/days/, filled by [Surveys]. They can be made again from the scans. */
object WholeDays {
    private fun folder(context: Context) = File(context.filesDir, "days").apply { mkdirs() }

    /** The newest first. */
    fun all(context: Context): List<LocalDate> = folder(context).list().orEmpty().filter { it.endsWith(".json") }
        .mapNotNull { runCatching { LocalDate.parse(it.removeSuffix(".json")) }.getOrNull() }.sortedDescending()

    fun read(context: Context, day: LocalDate): WholeDay? = jsonFile<WholeDay>("$day").read(folder(context))

    fun add(context: Context, new: List<Map<LocalDate, WholeDay>>) {
        new.flatMap { it.entries }.groupBy({ it.key }, { it.value }).forEach { (day, some) ->
            val all = some.fold(read(context, day) ?: WholeDay(), WholeDay::plus)
            if (!jsonFile<WholeDay>("$day").write(folder(context), all)) Log.w(TAG, "a day was not added to")
        }
    }
}
