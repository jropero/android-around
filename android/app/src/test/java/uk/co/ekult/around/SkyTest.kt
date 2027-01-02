package uk.co.ekult.around

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SkyTest {
    private fun one(system: String = "GPS", strength: Double = 30.0, height: Double = 45.0, direction: Double = 0.0, used: Boolean = true, number: Int = 7) =
        Satellite(system, strength, height, direction, used, number)

    @Test fun `nearest above the head, farther at the horizon`() {
        assertEquals(20_200, distanceKm(one(height = 90.0), null))
        assertEquals(25_800, distanceKm(one(height = 0.0), null))
        assertEquals("0.07", signalSeconds(20_200))
        fun beidou(model: String?) = distanceKm(one("BeiDou", height = 90.0), model?.let { Known("x", "2018-01-01", it, null) })
        assertEquals(35_800, beidou("BDS-3G"))
        assertEquals(35_800, beidou("BDS-2I"))
        assertEquals(35_800, beidou("BDS-3SI-CAST"))
        assertEquals(21_500, beidou("BDS-3M-SECM-A"))
        assertNull(beidou(null))
        assertNull(distanceKm(one("Galileo", number = 14), null))
        assertNull(distanceKm(one("other"), null))
    }

    @Test fun `what is known of each`() {
        val known = knownOf(sequenceOf("GPS 7\tInvented 7\t2018-06-10\tGPS-X\t150", "broken", "SBAS 120\tHelper\t2014\tABC\t"))
        assertEquals(setOf("GPS 7", "SBAS 120"), known.keys)
        assertNull(known.getValue("SBAS 120").watts)
        val facts = factsOf(one(), known["GPS 7"], "2027-01-02").toMap()
        assertEquals("2018-06-10, 8 years ago", facts["launched"])
        assertEquals("about 150 W", facts["sends with"])
        assertNull(facts["story"])
        assertEquals("United States", factsOf(one(), null, "2027-01-02").toMap()["run by"])
    }

    @Test fun `where to turn`() {
        assertEquals("Turn right by 20°", turnTo(one(direction = 10.0), Aim(350.0, 0.0)))
        assertEquals("Turn left by 20°", turnTo(one(direction = 350.0), Aim(10.0, 0.0)))
        assertEquals("In front of you", turnTo(one(direction = 5.0), Aim(0.0, 0.0)))
        assertEquals("Straight above your head", turnTo(one(height = 88.0, direction = 180.0), Aim(0.0, 0.0)))
    }

    @Test fun `where the phone is turned to`() {
        // Flat, its top to the north: its back points to the ground.
        aimOf(0.0, 0.0, 0.0, 1.0).let { assertEquals(0.0, it.heading, 0.01); assertEquals(-90.0, it.height, 0.01) }
        // Stood up, its back to the north: to the horizon.
        aimOf(0.70711, 0.0, 0.0, 0.70711).let { assertEquals(0.0, (it.heading + 180) % 360 - 180, 0.01); assertEquals(0.0, it.height, 0.01) }
        // Leaned back further by 45 degrees: half way up the sky, still to the north.
        aimOf(0.92388, 0.0, 0.0, 0.38268).let { assertEquals(0.0, (it.heading + 180) % 360 - 180, 0.01); assertEquals(45.0, it.height, 0.01) }
    }

    @Test fun `it points at the nearest, and at none when held down`() {
        val north = one(direction = 0.0, number = 1)
        val east = one(direction = 90.0, number = 2)
        assertEquals(north, pointedAt(listOf(north, east), Aim(350.0, 50.0)))
        assertNull(pointedAt(listOf(north, east), Aim(200.0, 45.0)))
        assertNull(pointedAt(listOf(north, east), Aim(0.0, -40.0)))
        assertNull(pointedAt(listOf(north), null))
        // Above the head every direction is the same.
        assertEquals(0.0, awayFrom(one(height = 90.0, direction = 10.0), Aim(200.0, 90.0)), 0.01)
    }

    @Test fun `how good the view is`() {
        fun some(count: Int, strength: Double, used: Boolean) = List(count) { one(strength = strength, used = used, number = it) }
        assertEquals(View.NOTHING, viewOf(some(9, 0.0, false)))
        assertEquals(View.WEAK, viewOf(some(3, 40.0, false)))
        assertEquals(View.WEAK, viewOf(some(6, 15.0, false)))
        assertEquals(View.FINDING, viewOf(some(6, 30.0, false)))
        assertEquals(View.PARTLY, viewOf(some(6, 25.0, true)))
        assertEquals(View.CLEAR, viewOf(some(6, 40.0, true)))
    }

    @Test fun `one that is not heard is not called heard`() {
        assertTrue(aboutSatellite(one(strength = 0.0, used = false), null).last().startsWith("not heard"))
        assertEquals("45° above the horizon, in the north", aboutSatellite(one(), null).first())
        assertEquals("SBAS", systemOf(2))
        assertEquals(listOf("GPS 12"), skyOf("s\t0\t1:12:30.0:10:20:1").map { it.key })
    }
}
