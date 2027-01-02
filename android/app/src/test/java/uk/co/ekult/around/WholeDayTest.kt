package uk.co.ekult.around

import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Invented values only. */
class WholeDayTest {
    private fun day(at: Long, vararg steps: Double?) = wholeDaysOf(at, listOf(Trace(Sense.MAGNET, 1, "", steps.toList())), ZoneOffset.UTC)

    @Test fun `the most of every 10 minutes, also over midnight`() {
        val first = LocalDate.ofEpochDay(100)
        val at = 101 * 86_400_000L - 20_000
        val days = day(at, 40.0, 50.04, 60.0, null)
        assertEquals(mapOf(143 to 50.0), days.getValue(first).most.getValue("MAGNET"))
        assertEquals(60.0, days.getValue(first.plusDays(1)).of(Sense.MAGNET)[0]!!, 0.0)
        assertNull(days.getValue(first).of(Sense.MAGNET)[0])
        assertEquals("23:50", WholeDay.clock(143))
    }

    @Test fun `all sources of a day come together, and the same one twice changes nothing`() {
        val first = LocalDate.ofEpochDay(100)
        val scan = day(100 * 86_400_000L, 40.0).getValue(first)
        val open = day(100 * 86_400_000L + 60_000, 900.0).getValue(first)
        assertEquals(900.0, (scan + open + scan).of(Sense.MAGNET)[0]!!, 0.0)
        assertEquals(scan + open, scan + open + open)
    }
}
