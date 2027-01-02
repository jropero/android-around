package uk.co.ekult.around

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** All networks and places here are invented; the way is in the middle of the sea. */
class WhereaboutsTest {
    private val minute = 60_000L
    private fun point(n: Int, level: Int = -60, levels: List<Int> = listOf(level)) = Point("Net $n", "02:00:00:00:00:%02d".format(n), level, 2437, 6, "[ESS]", levels = levels)
    private fun fix(lat: Double, t: Long = 5_000) = Fix(t, lat, -30.0, 5f)
    private fun scan(at: Long, points: List<Point>, vararg fixes: Fix, length: Long = 30_000) = Recording(at, length, emptyList(), points, fixes.toList())
    private val map = WifiMap().with(listOf(scan(minute, (1..4).map { point(it) }, fix(10.0))), short = false)

    @Test fun aScanWithoutGpsIsPlacedByItsNetworks() {
        val place = map.placeIn(scan(900 * minute, listOf(point(1), point(2), point(3), point(9))), listOf(-70))!!
        assertEquals(10.0, place.lat, 1e-9)
        assertTrue(place.about)
        assertEquals(150, place.accuracy)
        assertNull(map.placeIn(scan(900 * minute, listOf(point(1), point(2))), listOf(-70)))
    }

    @Test fun networksThatDoNotAgreePlaceNothing() {
        val far = map.with(listOf(scan(5 * minute, listOf(point(5), point(6), point(7)), fix(10.1))), short = true)
        assertNull(far.placeBy(listOf(1, 2, 5, 6).map { point(it).bssid to -60 }))
        // One that has moved does not matter.
        assertEquals(10.0, far.placeBy(listOf(1, 2, 3, 5).map { point(it).bssid to -60 })!!.lat, 1e-9)
    }

    @Test fun aNetworkIsWhereItWasHeardBest() {
        val twice = map.with(listOf(scan(5 * minute, (1..3).map { point(it, -50) }, fix(10.2))), short = true)
        assertEquals(10.2, twice.beacons[point(1).bssid]!!.lat, 1e-9)
        assertEquals(10.2, twice.with(listOf(scan(6 * minute, (1..3).map { point(it, -90) }, fix(10.3))), short = true).beacons[point(1).bssid]!!.lat, 1e-9)
        assertEquals(minute, twice.longTo)
        assertEquals(5 * minute, twice.shortTo)
    }

    @Test fun inALongScanOnlyTheNetworksOfThatMomentCount() {
        val way = map.with(listOf(scan(5 * minute, (5..7).map { point(it) }, fix(10.1))), short = false)
        val early = List(40) { if (it < 3) -60 else 0 }
        val late = List(40) { if (it > 30) -60 else 0 }
        val long = scan(900 * minute, (1..3).map { point(it, levels = early) } + (5..7).map { point(it, levels = late) }, length = LISTEN_MS)
        assertEquals(10.0, way.placeIn(long, List(40) { if (it == 1) -70 else 0 })!!.lat, 1e-9)
        assertEquals(10.1, way.placeIn(long, List(40) { if (it == 35) -70 else 0 })!!.lat, 1e-9)
    }

    @Test fun inTheSamePlaceBeforeAndAfter() {
        val stayed = map.with(listOf(scan(31 * minute, emptyList(), fix(10.0005))), short = true)
        assertEquals(10.00025, stayed.placeBy(15 * minute)!!.lat, 1e-6)
        assertNull(stayed.placeBy(40 * minute))
        assertNull(map.with(listOf(scan(31 * minute, emptyList(), fix(10.1))), short = true).placeBy(15 * minute))
        assertNull(map.with(listOf(scan(200 * minute, emptyList(), fix(10.0))), short = true).placeBy(15 * minute))
    }

    @Test fun withNewRulesAllAreTriedAgain() {
        val old = WifiMap(tried = setOf(1), rules = RULES - 1)
        assertEquals(setOf(2L), old.hasTried(listOf(2)).tried)
        assertEquals(setOf(2L, 3L), old.hasTried(listOf(2)).hasTried(listOf(3)).tried)
    }

    @Test fun aMeasuredPlaceIsBetter() {
        val about = Place(10.0, -30.0, 150, about = true)
        val exact = Place(10.1, -30.0, 5)
        val days = listOf(DayTally("1970-01-01", finds = mapOf("wilo" to DayCatch(1, true, 1, 1, about))))
        val at = java.time.LocalDateTime.of(1970, 1, 1, 12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertEquals(exact, days.with(Short(at, Tally(), listOf(Catch("wilo", true, 1, exact)))).single().finds["wilo"]!!.place)
        assertEquals(about, days.with(Short(at, Tally(), listOf(Catch("wilo", true, 1)))).single().finds["wilo"]!!.place)
    }

    @Test fun aSearchNeverSaysWhichDeviceItIs() {
        val names = Names(mapOf("0087" to "Garmin", "1234" to "Acme"), emptyMap(), emptyMap())
        fun sight(name: String?, advert: String) = sightOf(Heard("C0:00:00:00:00:01", AddressKind.STATIC, name, false, false, -60, 0, 0, 1, listOf(Advert(advert.unhex())), emptyList()), Decoder(names), names)
        assertEquals("Forerunner 265", searchOf(sight("Forerunner 265", "04ff8700 01"), Around(), hidden = false))
        assertEquals("Garmin watch or device bluetooth", searchOf(sight("Forerunner 265", "04ff8700 01"), Around(), hidden = true))
        val other = searchOf(sight("Mara's thing", "04ff3412 01"), Around(), hidden = false)
        assertEquals("Acme bluetooth", other)
        assertFalse("Mara" in other!!)
        assertNull(searchOf(sight("Mara's thing", "020106"), Around(), hidden = false))
    }
}
