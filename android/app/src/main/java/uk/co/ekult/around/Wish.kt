package uk.co.ekult.around

/** What somebody wants to have read. [sensors]: their kind and how often, in microseconds. [askMs]: how often the mobile network is asked; null is never. */
data class Wish(val gps: Boolean = false, val sensors: Map<Int, Int> = emptyMap(), val askMs: Long? = null)

/** All wishes as one: each thing once, as often as the most impatient one wants it. */
fun List<Wish>.together() = Wish(
    any { it.gps },
    flatMap { it.sensors.entries }.groupBy({ it.key }, { it.value }).mapValues { it.value.min() },
    mapNotNull { it.askMs }.minOrNull(),
)

/** Whether it is the turn of somebody who wants it every [askMs], when others may ask more often. */
fun isDue(now: Long, askedAt: Long?, askMs: Long) = askedAt == null || now - askedAt >= askMs - minOf(500, askMs / 4)
