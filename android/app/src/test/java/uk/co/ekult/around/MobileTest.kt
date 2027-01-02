package uk.co.ekult.around

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MobileTest {
    @Test fun `the sign alone is not 5G in use`() {
        assertEquals(Reach.NONE, Mobile("LTE", false, widths = listOf(20_000, 20_000, 10_000)).reach)
        assertEquals(Reach.POSSIBLE, Mobile("LTE", true, widths = listOf(20_000, 20_000)).reach)
        assertEquals(Reach.HEARD, Mobile("LTE", true, power = -100).reach)
        assertEquals(Reach.USED, Mobile("LTE", true, widths = listOf(20_000, 100_000), flows = true).reach)
        // Left from before.
        assertEquals(Reach.POSSIBLE, Mobile("LTE", true, widths = listOf(20_000, 100_000)).reach)
        assertEquals(Reach.USED, Mobile("NR", true).reach)
        assertNull(Mobile("other", false).reach)
    }

    @Test fun `written and read again`() {
        for (one in listOf(Mobile("LTE", true, -101, 7, listOf(20_000, 10_000), true), Mobile("other", false)))
            assertEquals(one, mobileOf("n\t5\t" + one.parts().joinToString("\t") { it?.toString().orEmpty() }))
        assertNull(mobileOf("n\t5"))
        assertNull(mobileOf("x\t5\t1\t90\t0\twifi\t1\t1\t1"))
    }

    @Test fun `a minute has its best, and near ones are joined`() {
        val here = Place(10.0, 20.0, 10)
        val reaches = List(12) { if (it == 3) 3 else if (it in 6..8) null else 1 }
        assertEquals(listOf(3 to 1, 1 to 1), spotsOf(reaches) { here }.map { it.reach to it.times })
        val all = listOf(ReachSpot(1, 1, here), ReachSpot(1, 2, Place(10.0001, 20.0001, 10)), ReachSpot(1, 1, Place(10.1, 20.0, 10)), ReachSpot(3, 1, here), ReachSpot(1, 1), ReachSpot(1, 1))
        assertEquals(listOf(3, 1, 1, 2), all.joinedSpots().map { it.times })
    }

    @Test fun `in a survey and among what is recorded`() {
        val lines = listOf("n\t0\tLTE\t1\t\t\t20000\t1", "n\t70000\tLTE\t1\t-90\t9\t20000,100000\t1", "n\t71000\tLTE\t1\t\t\t\t0")
        assertEquals(listOf(1, 3), surveyOf(0, true, { lines.asSequence() }) { null }.spots.map { it.reach })
        val trace = tracesOf(lines.asSequence()).first { it.sense == Sense.MOBILE }
        assertEquals("At best: 5G in use. Up to 120 MHz together.", trace.says)
        assertEquals(120.0, trace.steps[7]!!, 0.001)
    }
}
