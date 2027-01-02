package uk.co.ekult.around

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Invented lines only. */
class InventoryTest {
    private fun traces(vararg lines: String) = tracesOf(lines.asSequence()).associateBy { it.sense }

    @Test fun `every sense is there, also without a line`() {
        val all = traces("# around 1\tstarted 0")
        assertEquals(Sense.entries.toSet(), all.keys)
        assertTrue(all.values.all { it.count == 0 && it.steps.isEmpty() })
        assertEquals("Nothing in this scan. It is recorded since 1 January 2027.", all.getValue(Sense.LIGHT).says)
        assertEquals("Nothing in this scan.", all.getValue(Sense.SKY).says)
    }

    @Test fun `satellites count only when used`() {
        val sky = traces("s\t0\t1:10:0.0:18:132:0", "s\t10000\t1:10:30.0:18:132:1\t6:3:31.0:40:10:1\t3:4:20.0:5:5:0").getValue(Sense.SKY)
        assertEquals(listOf(0.0, 2.0), sky.steps)
        assertEquals("Up to 2 used at once, of GPS, Galileo. None in 50 % of the time.", sky.says)
        assertEquals("None could be used: usually that means under a roof.", traces("s\t0\t1:10:0.0:18:132:0").getValue(Sense.SKY).says)
    }

    @Test fun `only the serving cell counts, and a missing strength is none`() {
        fun cell(yes: String, id: Int, power: String) = "c\t-50\tCellInfoLte:{mRegistered=$yes CellIdentityLte:{ mCi=$id mPci=1 mAlphaLong=Invented Tel mAlphaShort=IT} rssi=-90 rsrp=$power rsrq=-9}"
        val cells = traces(cell("YES", 111, "-101"), cell("NO", 222, "-80"), cell("YES", 333, "2147483647")).getValue(Sense.CELLS)
        assertEquals("2 cells served your phone, of Invented Tel.", cells.says)
        assertEquals(listOf(-101.0), cells.steps)
        assertEquals(3, cells.count)
    }

    @Test fun `a still phone is not moved, and gravity is no shaking`() {
        val still = (0 until 50).map { "a\t${it * 200}\t0\t0\t9.8" }
        val shaken = (50 until 100).map { "a\t${it * 200}\t0\t0\t${if (it % 2 == 0) 6 else 13}" }
        val move = tracesOf((still + shaken).asSequence()).first { it.sense == Sense.SHAKE }
        assertEquals(0.0, move.steps[0]!!, 0.001)
        assertEquals(3.5, move.steps[1]!!, 0.001)
        assertEquals("The phone was moved in 50 % of the time.", move.says)
    }

    @Test fun `light stays as it was until it changes`() {
        val light = traces("i\t10000\t200", "i\t40000\t0").getValue(Sense.LIGHT)
        assertNull(light.steps[0])
        assertEquals(listOf(200.0, 200.0, 200.0, 0.0), light.steps.drop(1))
        assertEquals("Dark in 25 % of the time, at most 200 lux.", light.says)
    }

    @Test fun `a phone lying on its face is turned over`() {
        val tilt = traces("r\t0\t0\t0\t0.5\t0.8", "r\t1000\t1\t0\t0\t0", "r\t2000\t0.7\t0\t0\t0.7", "r\t3000\t0.7\t0\t0\t0.7").getValue(Sense.TILT)
        assertEquals("Flat with the screen up 25 % of the time, screen down 25 %, leaning or upright 50 %.", tilt.says)
    }

    @Test fun `broken lines and a resting phone`() {
        val all = traces("p\t0\t1.0\t2.0\t9", "m\t1000\tno\t1\t2", "a\t5", "", "g")
        assertEquals("No GPS: the phone was resting, and the last place was written again.", all.getValue(Sense.PLACE).says)
        assertEquals("Not readable.", all.getValue(Sense.MAGNET).says)
    }

    @Test fun `messages and speed over time`() {
        val all = traces("b\t0\t1\t1\t-60", "b\t10\t2\t1\t-60", "b\t10000\t1\t1\t-60", "g\t0\t1.0\t2.0\t8\t400\t1.0\t0")
        assertEquals("3 messages from 2 addresses.", all.getValue(Sense.BLUETOOTH).says)
        assertEquals(listOf(2.0, 1.0), all.getValue(Sense.BLUETOOTH).steps)
        assertEquals("10 s: 1.0 messages in 10 s", all.getValue(Sense.BLUETOOTH).stepText(1))
        assertEquals(3.6, all.getValue(Sense.PLACE).steps[0]!!, 0.001)
    }
}
