package uk.co.ekult.around

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Invented cells only. */
class SurveyTest {
    private fun cell(time: Int, id: Int, power: String, yes: String = "YES") =
        "c\t$time\tCellInfoLte:{mRegistered=$yes CellIdentityLte:{ mCi=$id mPci=1 mTac=9 mEarfcn=6300 mBands=[3] mAlphaLong=Invented Tel mAlphaShort=IT} CellSignalStrengthLte: rssi=-60 rsrp=$power rsrq=-9}"

    private fun place(step: Int) = Place(step.toDouble(), 0.0, 5)

    @Test fun `the channel tells the frequency, not the list of bands`() {
        val cell = servingOf(cell(0, 2561, "-101"))!!
        assertEquals("2561", cell.id)
        assertEquals("Invented Tel", cell.operator)
        assertEquals(-101, cell.power)
        assertEquals(800, megahertzOf(cell.channel!!))
        assertNull(servingOf(cell(0, 1, "-90", "NO")))
        assertNull(servingOf(cell(0, 1, "2147483647"))!!.power)
    }

    @Test fun `a 5G cell is read too`() {
        val cell = servingOf("c\t0\tCellInfoNr:{ mRegistered=YES CellIdentityNr:{ mPci = 1 mNrArfcn = 640000 mNci = 77 mAlphaLong = Invented mAlphaShort = I } ssRsrp = -99 }")!!
        assertEquals("77", cell.id)
        assertEquals("Invented", cell.operator)
        assertEquals(-99, cell.power)
        assertEquals(true, cell.modern)
    }

    @Test fun `a scan tells who served when, and where it was best`() {
        val lines = listOf(cell(-20, 2561, "-110"), cell(10_000, 2562, "-90"), cell(30_000, 2561, "-100"), "s\t10000\t1:1:30.0:10:10:1")
        val survey = surveyOf(1_000, true, { lines.asSequence() }, placeAt = ::place)
        assertEquals(listOf(0, 1, -1, 0), survey.cells)
        assertEquals(listOf(-110, -90, 0, -100), survey.powers)
        assertEquals(place(3), survey.antennas[0].place)
        assertEquals(10L, survey.antennas[1].mast)
        assertEquals(2.0, survey.peaks.getValue(Feat.CELLS.name).value, 0.0)
        assertEquals(Peak(1.0, 1, place(1)), survey.peaks[Feat.SKY.name])
        assertNull(survey.peaks[Feat.LIGHT.name])
    }

    @Test fun `the same cell of several scans is one, at the place where it was strongest`() {
        val a = Antenna("5", "X", 800, best = -100, times = 3, first = 50, place = place(1))
        val b = Antenna("5", "X", 800, best = -80, times = 1, first = 20, place = place(2))
        val unknown = Antenna("5", "X", best = 0, times = 1, first = 90)
        val all = SurveyBook(short = listOf(a, unknown), long = listOf(Survey(0, true, listOf(b), emptyList(), emptyList(), emptyMap()))).antennas()
        assertEquals(listOf(Antenna("5", "X", 800, best = -80, times = 5, first = 20, place = place(2))), all)
        assertEquals(2, listOf(a, a.copy(operator = "Y")).joined().size)
    }
}
