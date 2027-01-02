package uk.co.ekult.around

import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** All scans here are invented. */
class HuntTest {
    private val hour = 3_600_000L
    private val day = 24 * hour

    private fun haul(at: Long, vararg finds: Pair<String, Boolean>) = Haul(at, LISTEN_MS, 0, 0, 1, 1, 1, finds.map { (id, sure) -> Catch(id, sure, 1) })
    private fun short(date: String, vararg finds: Pair<String, Long>) = DayTally(date, scans = 1, finds = finds.associate { (id, at) -> id to DayCatch(at, true, 1, 1) })
    private fun told(album: Album, walks: List<Walk> = emptyList()) = outingsOf(album, walks, ZoneOffset.UTC)
    private fun Outing.ids() = fresh.map { it.id }.toSet()

    @Test fun theScansOfAWalkAreOneOuting() {
        val album = Album(listOf(haul(hour, "apple" to true), haul(2 * hour, "apple" to true, "wilo" to true)))
        val one = told(album, listOf(Walk(hour, listOf(hour, 2 * hour), metres = 900, end = 3 * hour))).single()
        assertEquals(Trip.WALK, one.trip)
        assertEquals(setOf("apple", "wilo"), one.ids())
        assertEquals(900, one.metres)
    }

    @Test fun newOnlyOnceAndTheNewestFirst() {
        val album = Album(listOf(haul(hour, "apple" to true, "wilo" to false), haul(5 * hour, "apple" to true, "wilo" to true)))
        val all = told(album, listOf(Walk(hour, listOf(hour), end = hour), Walk(5 * hour, listOf(5 * hour))))
        assertEquals(listOf(5 * hour, hour), all.map { it.at })
        assertEquals(listOf(setOf("wilo"), setOf("apple")), all.map { it.ids() })
        assertEquals(listOf(true, false), all.map { it.goesOn })
    }

    @Test fun onlyAWalkIsListedWithNothingNew() {
        val album = Album(listOf(haul(hour, "apple" to true), haul(2 * hour, "apple" to true), haul(3 * hour, "apple" to true)))
        val all = told(album, listOf(Walk(3 * hour, listOf(3 * hour))))
        assertEquals(listOf(Trip.WALK, Trip.SCAN), all.map { it.trip })
        assertTrue(all.first().fresh.isEmpty())
        assertEquals("apple", all.first().best?.id)
    }

    @Test fun firstFoundByTheHistory() {
        val album = Album(listOf(haul(2 * day, "apple" to true)), listOf(short("1970-01-02", "apple" to day + hour, "wilo" to day + 2 * hour)))
        val one = told(album).single()
        assertEquals(Trip.DAY, one.trip)
        assertEquals(day + hour, one.at)
        assertEquals(setOf("apple", "wilo"), one.ids())
    }

    @Test fun anErasedCollectionHasNoWalks() = assertTrue(told(Album(emptyList()), listOf(Walk(hour, listOf(hour), end = hour))).isEmpty())
}
