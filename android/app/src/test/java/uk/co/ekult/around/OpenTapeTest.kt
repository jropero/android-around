package uk.co.ekult.around

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Invented lines and places only. */
class OpenTapeTest {
    @get:Rule val temporary = TemporaryFolder()

    private fun survey(vararg lines: String, scans: List<LongRange> = emptyList()) = openSurveyOf(1_000_000, lines.asSequence(), scans)
    private fun cell(time: Int, id: Int, power: Int) = "c\t$time\tCellInfoLte:{mRegistered=YES mCi=$id mEarfcn=6300 mAlphaLong=Invented Tel mAlphaShort=IT rsrp=$power}"
    /** 5 times a second, to and fro by [by]. */
    private fun shaking(from: Int, until: Int, by: Int) = (from until until step 200).map { "a\t$it\t${10 + if (it / 200 % 2 == 0) by else -by}\t0\t0" }
    private fun SurveyBook.of(feat: Feat) = records().find { it.feat == feat }

    @Test fun `a magnet is a record, with its time and place`() {
        val peak = survey("m\t12000\t0\t300\t400", "m\t13000\t0\t30\t40", "g\t14000\t1.5\t2.5\t6\t0\t0\t0").peaks.getValue(Feat.MAGNET.name)
        assertEquals(Peak(500.0, 1, Place(1.5, 2.5, 6)), peak)
        assertNull(survey("m\t12000\t0\t300\t400", "g\t14000\t1.5\t2.5\t90\t0\t0\t0").peaks.getValue(Feat.MAGNET.name).place)
        assertNull(survey("m\t12000\t0\t300\t400", "g\t90000\t1.5\t2.5\t6\t0\t0\t0").peaks.getValue(Feat.MAGNET.name).place)
    }

    @Test fun `movement counts as in a scan, and only where 10 s are whole`() {
        val lines = shaking(0, 10_000, 3) + shaking(10_000, 12_000, 9)
        val peak = survey(*lines.toTypedArray()).peaks.getValue(Feat.SHAKE.name)
        assertEquals(surveyOf(1_000_000, true, { shaking(0, 10_000, 3).asSequence() }) { null }.peaks.getValue(Feat.SHAKE.name), peak)
        assertEquals(3.0, peak.value, 0.001)
        assertNull(survey(*shaking(0, 2_000, 9).toTypedArray()).peaks[Feat.SHAKE.name])
    }

    @Test fun `an antenna counts once in 10 s, and not during a scan`() {
        val lines = arrayOf(cell(0, 2561, -100), cell(2_000, 2561, -90), cell(4_000, 2561, -95), cell(12_000, 2561, -99), cell(50_000, 2561, -80))
        val one = survey(*lines, scans = listOf(1_040_000L..1_070_000L)).antennas.single()
        assertEquals(2, one.times)
        assertEquals(-90, one.best)
        assertEquals(3, survey(*lines).antennas.single().times)
    }

    @Test fun `the higher one is the record`() {
        fun scan(at: Long, value: Double) = Survey(at, true, emptyList(), emptyList(), emptyList(), mapOf(Feat.MAGNET.name to Peak(value, 2)))
        val open = survey("m\t12000\t0\t300\t400", "s\t12000\t1:1:0.0:10:10:0", cell(0, 2561, -100))
        val book = SurveyBook(long = listOf(scan(5, 90.0))).withOpen(1_000_000, listOf(open))
        assertEquals(Record(Feat.MAGNET, 500.0, 1_010_000, null, null), book.of(Feat.MAGNET))
        assertEquals(1, book.antennas().size)
        // Nothing to boast of, and only scans compare the number of antennas.
        assertNull(book.of(Feat.SKY))
        assertNull(book.of(Feat.CELLS))
        assertEquals(Record(Feat.MAGNET, 700.0, 20_007, null, 7), book.copy(long = listOf(scan(7, 700.0))).of(Feat.MAGNET))
        // A lower one later changes nothing, and without any scan it is there too.
        assertEquals(500.0, SurveyBook().withOpen(1, listOf(open)).withOpen(2, listOf(survey("m\t0\t0\t3\t4"))).of(Feat.MAGNET)!!.value, 0.0)
    }

    @Test fun `each gets the same line, and a file that was cut off can be read`() {
        val file = File(temporary.root, "1$LOG")
        val log = RawLog(file, 1)
        val live = LiveLines()
        val both = Tee(live, log)
        both.line("m", 500L, 3f, 4f, 0f)
        log.flush()
        both.line("m", 700L, 6f, 8f, 0f)
        log.close()
        assertEquals(2, live.window(1_000).lines.size)
        assertTrue("m\t700\t6.0\t8.0\t0.0" in rawText(file)!!.lines())
        file.writeBytes(file.readBytes().dropLast(12).toByteArray())
        assertTrue("m\t500\t3.0\t4.0\t0.0" in rawText(file)!!.lines())
    }

    @Test fun `short scans count in the records too, and each hour is a bar`() {
        fun one(at: Long, value: Double) = Survey(at, true, emptyList(), emptyList(), emptyList(), mapOf(Feat.MAGNET.name to Peak(value, 0)))
        val hour = 3_600_000L
        val book = SurveyBook(long = listOf(one(hour, 90.0))).withShort(5, listOf(one(hour + 1, 120.0), one(3 * hour, 50.0))).withOpen(6, listOf(one(3 * hour + 5, 70.0)))
        assertEquals(Record(Feat.MAGNET, 120.0, hour + 1, null, hour + 1), book.of(Feat.MAGNET))
        assertEquals(listOf(120.0, 70.0), book.bars(Feat.MAGNET).map { it.value })
    }

    @Test fun `its access points are as in a scan`() {
        val about = "W\t1\t02:00:00:00:00:01\tInvented\t5180\t2\t5210\t0\t6\tfalse\t[RSN]\t48/0/0102\t255/35/0a"
        val point = pointsOf(sequenceOf(about, "w\t-500\t1\t-70", "w\t12000\t1\t-60", "w\t13000\t9\t-50")).single()
        assertEquals(listOf("Invented", "5 GHz", "[RSN]"), listOf(point.ssid, point.band, point.capabilities))
        assertEquals(-60, point.level)
        assertEquals(6, point.generation)
        assertEquals(listOf(-70, -60, 0), point.levels.take(3))
        assertEquals(listOf(48, EXTENDED + 35), point.elements.map { it.first })
        val book = NameBook().with(5, listOf(point), short = true).withOpen(9, listOf(point)).withOpen(9, listOf(point))
        assertEquals(2, book.names.getValue("Invented").scans)
    }

    private val log = listOf(
        "A\t1\t02:00:00:00:00:01\tPUBLIC\tfalse\t", "D\t2\t05094c616d70", "b\t1000\t1\t2\t-70\t0\t1\t0\t0\t0\ttrue", "b\t29000\t1\t2\t-60\t0\t1\t0\t0\t0\ttrue",
        "A\t3\t02:00:00:00:00:02\tPUBLIC\tfalse\t", "b\t100000\t3\t2\t-50\t0\t1\t0\t0\t0\tfalse", "b\t329000\t3\t2\t-80\t0\t1\t0\t0\t0\tfalse",
    )

    @Test fun `it is read as a scan, whole or a part of it`() {
        val whole = openScanOf(1_000, log.asSequence())
        assertEquals(2, whole.heard.size)
        val lamp = whole.heard.first { it.address.endsWith("01") }
        assertEquals(listOf("Lamp", -60, 2, 1000L, 29_000L, true), listOf(lamp.name, lamp.level, lamp.times, lamp.first, lamp.last, lamp.connectable))
        assertEquals(listOf(-70, 0, -60), lamp.levels.take(3))
        val later = openScanOf(1_000, log.asSequence(), 300_000, 330_000)
        assertEquals(301_000L, later.at)
        assertEquals(29_000L, later.heard.single().first)
    }

    @Test fun `it counts as a short scan for every 5 minutes, and only if that is whole`() {
        assertEquals(listOf(0L, 300_000L), shortsIn(log.asSequence()))
        assertEquals(listOf(0L), shortsIn(log.dropLast(1).asSequence()))
        assertEquals(emptyList<Long>(), shortsIn(log.take(3).asSequence()))
    }

    @Test fun `its finds count without changing the averages`() {
        val noon = 1_700_000_000_000
        val days = emptyList<DayTally>().with(Short(noon, Tally(addresses = 4), listOf(Catch("pokemon", true, 1))))
            .with(Short(noon - 1_000, Tally(), listOf(Catch("pokemon", true, 2), Catch("drone", true, 1)), counts = false))
        val day = days.single()
        assertEquals(listOf(1, 4), listOf(day.scans, day.sum.addresses))
        assertEquals(setOf("pokemon", "drone"), day.finds.keys)
        assertEquals(noon - 1_000, day.finds.getValue("pokemon").at)
    }
}
