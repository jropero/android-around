package uk.co.ekult.around

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** All names, addresses and times are invented. */
class RecentTest {
    private fun sight(id: String, levels: List<Int>, first: Long = 100, last: Long = 20_000, level: Int = -60) =
        Sight(id, Meaning(Kind.APPLE, "Invented"), null, id, false, false, level, first, last, 1, emptyList(), emptyList(), true, AddressKind.PUBLIC, 0, levels)
    private fun point(bssid: String, levels: List<Int>, inUse: Boolean = false) = Point("InventedNet", bssid, -50, 2437, 4, "[RSN-PSK][ESS]", emptyList(), levels, inUse)
    private fun around(sights: List<Sight>, points: List<Point> = emptyList()) = Around(at = 30_000, sights = sights, points = points, recorded = true)

    @Test fun theClockJumpsOverTheGaps() {
        val recent = Recent.of(
            listOf(1_000L to 30_000L, 301_000L to 30_000L),
            listOf(around(listOf(sight("A", listOf(-60, 0, 0)))), around(listOf(sight("A", listOf(-55, 0, 0))))),
        )!!
        assertEquals(2, recent.scans)
        assertEquals(60_000L, recent.virtualLength)
        assertEquals(1_000L, recent.clock(0f))
        assertEquals(16_000L, recent.clock(15_000f))
        assertEquals(301_000L, recent.clock(30_000f))
        assertEquals(316_000L, recent.clock(45_000f))
        assertEquals(331_000L, recent.clock(60_000f))
    }

    @Test fun theSameAddressIsOneInAllScans() {
        val a1 = IntArray(STEPS); a1[0] = -60
        val a2 = IntArray(STEPS); a2[1] = -70
        val b2 = IntArray(STEPS); b2[0] = -55
        val p1 = IntArray(STEPS); p1[0] = -50
        val p2 = IntArray(STEPS); p2[2] = -40
        val recent = Recent.of(
            listOf(1_000L to 30_000L, 301_000L to 30_000L),
            listOf(
                around(listOf(sight("A", a1.toList(), first = 100, last = 2_000)), listOf(point("00:11:22:33:44:01", p1.toList()))),
                around(listOf(sight("A", a2.toList(), first = 500, last = 9_000, level = -70), sight("B", b2.toList())), listOf(point("00:11:22:33:44:01", p2.toList(), true))),
            ),
        )!!
        val whole = recent.around
        assertEquals(60_000L, whole.at)
        assertEquals(2, whole.sights.size)
        val a = whole.sights.single { it.id == "A" }
        assertEquals(-60, a.levels[0])
        assertEquals(-70, a.levels[4])
        assertEquals(0, a.levels[1])
        assertEquals(2, a.times)
        assertEquals(100L, a.first)
        assertEquals(39_000L, a.last)
        assertEquals(-60, a.level)
        val b = whole.sights.single { it.id == "B" }
        assertEquals(-55, b.levels[3])
        val p = whole.points.single()
        assertEquals(-50, p.levels[0])
        assertEquals(-40, p.levels[5])
        assertTrue(p.inUse)
        assertEquals(60_000L, whole.wifiAt)
        assertNull(Recent.of(emptyList(), emptyList()))
    }

    @Test fun onlyTheLastTenMinutesCount() {
        fun snap(at: Long) = Snap(at, 30_000, List(Group.entries.size) { 0 }, 0, 0, false)
        val snaps = listOf(snap(1_000L), snap(400_000L), snap(700_000L), snap(1_000_000L))
        assertEquals(listOf(400_000L, 700_000L, 1_000_000L), Recent.lastTen(snaps, 1_000_000L).map { it.at })
        assertEquals(listOf(1_000_000L), Recent.lastTen(snaps, 1_600_000L).map { it.at })
        assertTrue(Recent.lastTen(snaps, 2_000_000L).isEmpty())
    }
}
