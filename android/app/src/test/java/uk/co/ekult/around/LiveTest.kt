package uk.co.ekult.around

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Invented lines only. */
class LiveTest {
    private fun LiveLines.at(now: Long) = liveOf(window(now)).associateBy { it.sense }

    @Test fun `the last minute moves on, and now is at its end`() {
        val lines = LiveLines()
        lines.line("m", 10_000L, 3f, 4f, 0f)
        lines.line("m", 99_500L, 0f, 50f, 0f)
        val magnet = lines.at(100_000).getValue(Sense.MAGNET)
        assertEquals(LIVE_STEPS, magnet.trace.steps.size)
        assertEquals(50.0, magnet.trace.steps.last()!!, 0.001)
        assertEquals(1, magnet.trace.count)
        assertEquals(50.0, magnet.value!!, 0.001)
        assertNull(lines.at(120_000).getValue(Sense.MAGNET).value)
    }

    @Test fun `light stays until it changes, also after a minute`() {
        val lines = LiveLines()
        lines.line("i", 1_000L, 120f)
        assertEquals(120.0, lines.at(200_000).getValue(Sense.LIGHT).value!!, 0.001)
    }

    @Test fun `the same list of networks counts once`() {
        val lines = LiveLines()
        repeat(2) { n -> listOf("one", "two").forEach { lines.line("w", 50_000L + n * 10_000, it, -60, 777L) } }
        val wifi = lines.at(70_000).getValue(Sense.WIFI)
        assertEquals(2, wifi.trace.count)
        assertEquals(2.0, wifi.value!!, 0.0)
    }

    @Test fun `a neighbour does not hide the serving cell`() {
        val lines = LiveLines()
        lines.line("c", 99_000L, "CellInfoLte:{mRegistered=YES mCi=2561 mEarfcn=6300 mAlphaLong=Invented Tel mAlphaShort=IT rsrp=-95}")
        lines.line("c", 99_000L, "CellInfoLte:{mRegistered=NO mCi=268435455 mEarfcn=1300 mAlphaLong= mAlphaShort= rsrp=-120}")
        val cell = lines.at(100_000).getValue(Sense.CELLS)
        assertEquals("Invented Tel, 800 MHz", cell.detail)
        assertEquals(-95.0, cell.value!!, 0.0)
    }

    @Test fun `small gaps are filled, long ones are not`() {
        assertEquals(listOf(null, 1.0, 1.0, null, 2.0), held(listOf(null, 1.0, null, null, 2.0), 2))
        assertEquals(listOf(1.0, null), held(listOf(1.0, null), 1))
    }

    @Test fun `the compass`() {
        assertEquals(0.0, poseOf("r\t0\t0\t0\t0\t1")!!.heading, 0.01)
        assertEquals("flat, screen up", poseOf("r\t0\t0\t0\t0\t1")!!.says)
        // Turned a quarter to the left: its top points west.
        assertEquals("west", directionOf(poseOf("r\t0\t0\t0\t0.70711\t0.70711")!!.heading))
        // Stood up with the screen towards the south: its back points north.
        val standing = poseOf("r\t0\t0.70711\t0\t0\t0.70711")!!
        assertEquals("standing", standing.says)
        assertEquals("north", directionOf(standing.heading))
        assertEquals("north", directionOf(359.0))
        assertNull(poseOf("r\t0\t1"))
    }
}
