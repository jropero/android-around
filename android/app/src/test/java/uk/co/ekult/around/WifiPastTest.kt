package uk.co.ekult.around

import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Invented networks only. */
class WifiPastTest {
    private val zone = ZoneId.of("UTC")
    private val hour = 3_600_000L

    private fun scan(at: Long, vararg lines: String) = pastOf(at, lines.asSequence())
    private fun home(at: Long, load: String) = scan(at, "W\t1\taa\tInvented\t2412\t0", "w\t5\t1\t-60", "w\t9\t1\t-50", "l\t5\taa\t$load", "o\t5\taa\tInvented\t-50")

    @Test fun `names that belong together`() {
        assertEquals(1, listOf("Invented", "Invented 5 GHz", "Invented_EXT", "INVENTED-2.4G").map(::familyOf).distinct().size)
        assertEquals(familyOf("Box_2GHz_AB12"), familyOf("Box_5GHz_AB12"))
        assertEquals(listOf(true, false), listOf("Invented_EXT", "Next").map(::isRepeater))
        assertEquals("5 ghz", familyOf("5 GHz"))
        assertTrue(familyOf("Invented") != familyOf("Invented Guest"))
    }

    @Test fun `each scan counts once`() {
        val one = pastOf(0, sequenceOf("W\t1\taa\tInvented\t2412\t0", "w\t5\t1\t-60", "w\t9\t1\t-50", "l\t5\taa\t0200330000", "l\t9\taa\t0400990000", "W\t2\tbb\t\t2412\t0", "w\t5\t2\t-60", "l\t5\taa\tzz"))
        val sum = one.points.getValue("aa").sum
        assertEquals(HourSum(1, -50, 1, 3.0, 4, 40.0, 60), sum)
        assertEquals(setOf("aa"), one.points.keys)
    }

    @Test fun `by day and hour`() {
        val book = PastBook().with(listOf(home(0, "0200330000"), home(1000, "0400330000"), home(25 * hour, "0600000000")), zone)
        val point = book.points.getValue("aa")
        assertEquals(3.0, point.hour(0).meanDevices!!, 0.001)
        assertEquals(6.0, point.days.getValue("1970-01-02").getValue(1).meanDevices!!, 0.001)
        assertNull(point.hour(5).meanDevices)
        assertEquals(3, book.scans)
        assertEquals(mapOf(2412 to 3), point.channels)
        assertEquals(listOf("1970-01-02", "1970-01-01"), book.lastDays(14).map { it.toString() })
    }

    @Test fun `a network of several access points`() {
        fun both(at: Long) = scan(at, "W\t1\taa\tInvented\t2412\t0", "W\t2\tbb\tInvented 5 GHz\t5200\t2", "w\t5\t1\t-60", "w\t5\t2\t-70", "l\t5\taa\t0200330000", "l\t5\tbb\t0300000000", "o\t5\tbb\tInvented 5 GHz\t-50")
        val book = PastBook().with(List(3) { both(it * 1000L) }, zone)
        val one = book.networks().single()
        assertTrue(one.own)
        assertEquals(5.0, one.devices!!, 0.001)
        assertEquals(20.0, one.busy!!, 0.001)
        assertEquals("Invented", one.name)
        assertEquals(listOf("2.4 GHz", "5 GHz"), one.parts.map { it.first }.sorted())
        assertEquals(5.0, one.devicesAt(0).sumOf { it!! }, 0.001)
        assertEquals(listOf(null, null), one.devicesAt(0, "1970-01-02"))
        // Too few told it.
        assertNull(PastBook().with(listOf(both(0)), zone).networks().single().devices)
    }
}
