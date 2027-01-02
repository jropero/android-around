package uk.co.ekult.around

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Where something new came from: a whole walk, one 10-minute scan, or the short scans of a day. */
enum class Trip { WALK, SCAN, DAY }

/** [at]: the start of the walk or scan; for a day, its first new find. [fresh]: caught then for the first time ever, the rarest first. [best]: the rarest thing met, new or not. */
class Outing(val trip: Trip, val at: Long, val fresh: List<Species>, val best: Species? = null, val metres: Int = 0, val goesOn: Boolean = false)

private fun dayOf(at: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()

/**
 * The hunt told outing by outing, the newest first. Each type that was caught is new in exactly one of them. All walks are there, also
 * those with nothing new; single scans and days only with something new. Walks that the collection knows nothing of (it was erased since) are not.
 */
fun outingsOf(album: Album, walks: List<Walk>, zone: ZoneId = ZoneId.systemDefault()): List<Outing> {
    val first = album.caught.mapNotNull { one -> album.firstOf(one)?.let { it to one } }
    val byScan = first.filter { !it.first.short }.groupBy({ it.first.at }, { it.second })
    val known = album.hauls.associateBy { it.at }
    fun List<Species>.rarestFirst() = sortedByDescending { it.grade }
    val ofWalks = walks.mapNotNull { walk ->
        val hauls = walk.parts.distinct().mapNotNull(known::get)
        if (hauls.isEmpty()) return@mapNotNull null
        val best = hauls.flatMap { it.finds }.filter { it.sure }.mapNotNull { speciesOf(it.id) }.maxByOrNull { it.grade }
        Outing(Trip.WALK, walk.at, hauls.flatMap { byScan[it.at].orEmpty() }.rarestFirst(), best, walk.metres, walk.end == null)
    }
    val walked = walks.flatMapTo(HashSet()) { it.parts }
    val ofScans = byScan.filterKeys { it !in walked }.map { (at, fresh) -> Outing(Trip.SCAN, at, fresh.rarestFirst(), fresh.maxByOrNull { it.grade }) }
    val ofDays = first.filter { it.first.short }.groupBy { dayOf(it.first.at, zone) }.values
        .map { all -> all.map { it.second }.let { fresh -> Outing(Trip.DAY, all.minOf { it.first.at }, fresh.rarestFirst(), fresh.maxByOrNull { it.grade }) } }
    return (ofWalks + ofScans + ofDays).sortedByDescending { it.at }
}
