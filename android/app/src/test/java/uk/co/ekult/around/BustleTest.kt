package uk.co.ekult.around

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Invented cells only. */
class BustleTest {
    private fun line(time: Long, quality: Int, clean: Int = 18, id: Int = 7) =
        "c\t$time\tCellInfoLte:{mRegistered=YES CellIdentityLte:{ mCi=$id mPci=1 mEarfcn=6300 mAlphaLong=Invented mAlphaShort= } CellSignalStrengthLte: rssi=-60 rsrp=-90 rsrq=$quality rssnr=$clean cqi=1 ta=1 level=1}"

    @Test fun `only a clean signal tells`() {
        assertEquals(-5, cellOf(line(0, -5))!!.telling)
        assertNull(cellOf(line(0, -5, clean = 14))!!.telling)
        assertEquals(listOf(Bustle.QUIET, Bustle.SOME, Bustle.BUSY), listOf(-6, -9, -10).map(::bustleOf))
    }

    @Test fun `the middle of the last readings, of this cell`() {
        fun look(time: Long, quality: Int, id: Int = 7) = lookOf(time, listOf(line(0, quality, id = id)))
        val looks = listOf(look(0, -3), look(40_000, -11), look(42_000, -4), look(44_000, -10))
        assertEquals(-10, qualityNow(looks, 44_000))
        assertNull(qualityNow(looks.take(3), 42_000))
        assertNull(qualityNow(looks + look(46_000, -5, id = 8), 46_000))
    }

    @Test fun `added up over scans`() {
        fun scan(vararg qualities: Int) = surveyOf(0, true, { qualities.mapIndexed { i, q -> line(i * 10_000L, q) }.asSequence() }) { null }.antennas.single()
        val busy = scan(-11, -12)
        assertNull(busy.mostly())
        assertEquals(Bustle.BUSY, (busy + scan(-11, -4)).mostly())
        assertEquals(listOf(1, 0, 3), (busy + scan(-11, -4)).bustle)
    }
}
