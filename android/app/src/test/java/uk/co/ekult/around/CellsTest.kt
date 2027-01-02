package uk.co.ekult.around

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Invented cells only. */
class CellsTest {
    private fun line(id: Int?, pci: Int, power: Int, ta: Int = Int.MAX_VALUE, channel: Int = 6300) =
        "c\t0\tCellInfoLte:{mRegistered=${if (id == null) "NO" else "YES"} CellIdentityLte:{ mCi=${id ?: 268435455} mPci=$pci mTac=9 mEarfcn=$channel mAlphaLong=${if (id == null) "" else "Invented"} mAlphaShort= } CellSignalStrengthLte: rssi=-60 rsrp=$power rsrq=-9 rssnr=12 cqi=1 ta=$ta level=1}"

    @Test fun `all that a cell tells`() {
        val cell = cellOf(line(2561, 7, -98, ta = 2))!!
        assertEquals(listOf("2561", "6300/7", "Invented", "800 MHz"), listOf(cell.id, cell.code, cell.operator, cell.air()))
        assertEquals(listOf(-98, 12, 2), listOf(cell.power, cell.clean, cell.advance))
        assertNull(cellOf(line(1, 1, -98))!!.advance)
        assertEquals("", cellOf(line(null, 8, -110))!!.id)
        assertNull(servingOf(line(null, 8, -110)))
    }

    @Test fun `a distance is never more exact than it is`() {
        assertEquals("less than 80 m away", farText(0))
        assertEquals("about 160 to 230 m away", farText(2))
    }

    @Test fun `a neighbour is known only if its code is of one cell`() {
        val all = listOf(Antenna("1", "Invented", code = "6300/1"), Antenna("2", "Invented", code = "6300/8"), Antenna("3", "Invented", code = "6300/9"), Antenna("4", "Invented", code = "6300/9"))
        assertEquals(2, metOf(cellOf(line(null, 8, -110))!!, all)?.number)
        assertNull(metOf(cellOf(line(null, 9, -110))!!, all))
        assertNull(metOf(cellOf(line(null, 5, -110))!!, all))
        assertEquals(1, metOf(cellOf(line(1, 99, -90))!!, all)?.number)
    }

    @Test fun `who serves and who is next to it`() {
        val look = lookOf(0, listOf(line(null, 8, -110), line(5, 7, -98), line(null, 9, -90), line(null, 9, -95), "c\t0\tnonsense"))
        assertEquals("5", look.serving?.id)
        assertEquals(listOf(-90, -110), look.others.map { it.power })
    }

    @Test fun `passed on, and the distance stays with its cell`() {
        fun look(time: Long, id: Int?, ta: Int = Int.MAX_VALUE) = lookOf(time, listOfNotNull(id?.let { line(it, it, -90, ta) }))
        val one = Glimpses().with(look(1, 10, ta = 3)).with(look(2, 10)).with(look(3, null))
        assertEquals(1L to 3, one.advance)
        assertEquals(emptyList<Handover>(), one.handovers)
        val two = one.with(look(4, 20))
        assertEquals(listOf(Handover(4, 0, 1)), two.handovers)
        assertNull(two.advance)
        assertEquals(listOf("10", "20"), two.with(look(5, 10)).ids)
        assertEquals(Glimpses.MOST, (0..200).fold(Glimpses()) { all, t -> all.with(look(t.toLong(), 10)) }.all.size)
    }
}
