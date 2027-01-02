package uk.co.ekult.around

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class TextsTest {
    private val at = LocalDateTime.of(2026, 6, 3, 9, 5, 7).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test
    fun `dates and times`() {
        assertEquals("Wed 3 Jun, 09:05", whenText(at))
        assertEquals("Wed 3 Jun", dayText(at))
        assertEquals("3 Jun", shortDayText(at))
        assertEquals("09:05", clockText(at))
        assertEquals("09:05:07", secondsText(at))
    }

    @Test
    fun `lengths and numbers`() {
        assertEquals("59 s", span(59_999))
        assertEquals("75 min", span(75 * 60_000))
        assertEquals("1 h 15 min", longSpan(75 * 60_000))
        assertEquals("1 address", countOf(1, "address", "addresses"))
        assertEquals("0 scans", countOf(0, "scan"))
        assertEquals("999 m", metresText(999))
        assertEquals("1.5 km", metresText(1_500))
    }
}
