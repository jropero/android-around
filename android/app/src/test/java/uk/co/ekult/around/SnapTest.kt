package uk.co.ekult.around

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SnapTest {
    private fun at(hour: Int, minute: Int) = LocalDate.of(2027, 2, 3).atTime(hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private fun snap(hour: Int, minute: Int, apple: Int, tags: Int = 0, moved: Boolean = false) =
        Snap(at(hour, minute), 30_000, Group.entries.map { if (it == Group.APPLE) apple else if (it == Group.WIFI) 7 else 0 }, 12, tags, moved)

    @Test fun theNameOfTheFileSaysItAll() {
        val one = snap(8, 5, 20, tags = 2, moved = true)
        assertEquals(one, Snap.of(one.file))
        assertEquals(20, one.devices)
        assertEquals(7, one.wifi)
        for (bad in listOf("new", "123.log.gz", "1-2-3.json", "1-2-3.4-5-6-0.json.gz")) assertNull(bad, Snap.of(bad))
    }

    @Test fun everyFiveMinutes() {
        val day = LocalDate.of(2027, 2, 3)
        assertEquals(day.atTime(12, 5), nextSnap(day.atTime(12, 0)))
        assertEquals(day.atTime(13, 0), nextSnap(day.atTime(12, 58, 30)))
        assertEquals(day.plusDays(1).atTime(0, 0), nextSnap(day.atTime(23, 57)))
    }

    @Test fun gpsEveryFifteenMinutes() {
        val day = LocalDate.of(2027, 2, 3)
        assertTrue(gpsForShort(day.atTime(9, 0)))
        assertTrue(gpsForShort(day.atTime(9, 15)))
        assertTrue(gpsForShort(day.atTime(9, 45)))
        assertFalse(gpsForShort(day.atTime(9, 5)))
        assertFalse(gpsForShort(day.atTime(9, 20)))
    }

    @Test fun nightsOfTheTrialStayFree() {
        assertEquals(LocalDateTime.of(2027, 1, 1, 7, 0), nextSnap(LocalDateTime.of(2026, 12, 31, 23, 56)))
        assertEquals(LocalDateTime.of(2027, 1, 7, 7, 0), nextSnap(LocalDateTime.of(2027, 1, 7, 3, 12)))
        assertFalse(isPaused(LocalDateTime.of(2027, 1, 7, 7, 0)))
        assertFalse(isPaused(LocalDateTime.of(2027, 1, 8, 3, 0)))
    }

    @Test fun aDayWithGaps() {
        val day = Day(listOf(snap(8, 0, 10), snap(8, 5, 30, tags = 1), snap(9, 0, 5, moved = true)))
        assertEquals(8 * 12, day.first)
        assertEquals(9 * 12, day.last)
        assertEquals("08:05", Day.clock(day.first + 1))
        assertEquals(30f, day.countAt(Group.APPLE, Film.restAt(day.first + 1)), 0.001f)
        // After a gap it does not count up from nothing.
        assertEquals(5f, day.countAt(Group.APPLE, day.last * STEP_MS.toFloat()), 0.001f)
        assertFalse(day.isKnown(Group.APPLE, day.first + 2))
        assertEquals("the most of the day: 30 devices", day.captionAt(day.first + 1))
        assertEquals("no scan at this time", day.captionAt(day.first + 2))
        assertEquals("another place: the Wi-Fi around changed", day.captionAt(day.last))
    }

    @Test fun anotherPlace() {
        fun scan(vararg ends: Int) = Recording(0, 30_000, emptyList(), ends.map { Point("x", "00:11:22:33:44:%02x".format(it), -60, 2437, 6, "[ESS]") })
        val before = setOf("00:11:22:33:44:01", "00:11:22:33:44:02", "00:11:22:33:44:03")
        assertFalse(Snap.of(scan(1, 2, 9), emptyList(), before).moved)
        assertTrue(Snap.of(scan(7, 8, 9), emptyList(), before).moved)
        // Too few to tell.
        assertFalse(Snap.of(scan(7), emptyList(), before).moved)
        assertFalse(Snap.of(scan(7, 8, 9), emptyList(), emptySet()).moved)
    }
}
