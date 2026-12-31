package uk.co.ekult.around

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MomentTest {
    private fun sight(id: String, levels: List<Int>, minutes: Int = 1, level: Int = -50, tag: Boolean = false) = Sight(
        id, Meaning(if (tag) Kind.LOST else Kind.SILENT, "x", airTag = tag), null, null, false, false, level, 0, 100_000, 1, null, emptyList(), false,
        AddressKind.CHANGING, minutes, levels,
    )
    private val network = Point("Home", "00:11:22:33:44:50", -40, 2437, 6, "[ESS]", levels = listOf(0, -70, 0, 0, 0))

    @Test fun onlyWhatWasThereThen() {
        val scan = Around(at = 50_000, sights = listOf(sight("a", listOf(-60, 0, 0, 0, -80)), sight("b", listOf(0, 0, 0, 0, -70))), points = listOf(network), recorded = true)
        assertEquals(listOf("a"), scan.at(0).sights.map { it.id })
        // Two steps later it still counts as there, not after.
        assertEquals(-60, scan.at(2).sights.single().level)
        assertTrue(scan.at(3).sights.isEmpty())
        assertEquals(setOf("a", "b"), scan.at(4).sights.map { it.id }.toSet())
        assertEquals(-70, scan.at(1).points.single().level)
        // The list of networks is often not complete: they stay for three more steps.
        assertEquals(-70, scan.at(4).points.single().level)
        assertTrue(scan.at(0).points.isEmpty())
        val last = scan.at(4).sights.first { it.id == "b" }
        assertEquals(60, last.history.size)
        assertEquals(-70, last.history.last())
        assertNull(last.history.first())
    }

    @Test fun olderScansOnlyKnowTheMinutes() {
        val scan = Around(at = LISTEN_MS, sights = listOf(sight("a", emptyList(), minutes = 0b10)), points = listOf(network.copy(levels = emptyList())), recorded = true)
        assertTrue(scan.at(5).sights.isEmpty())
        assertEquals(-50, scan.at(6).sights.single().level)
        assertNull(scan.at(6).wifiAt)
    }

    @Test fun stepsAndAirTags() {
        assertEquals(60, stepsIn(LISTEN_MS + 754))
        assertEquals(1, stepsIn(2_000))
        val scan = Around(sights = listOf(sight("a", listOf(-60, -60)), sight("t", listOf(0, -90), tag = true)))
        assertEquals(setOf(1), scan.airTagSteps(2))
    }
}
