package uk.co.ekult.around

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryTest {
    private val minute = 60_000L

    private fun heard(name: Int, levels: List<Int>) = Heard("02:00:00:00:00:0$name", AddressKind.CHANGING, null, false, false, -60, 0, 0, 1, emptyList(), emptyList(), 1, levels)

    @Test fun `one that was heard counts for 30 seconds`() = assertEquals(listOf(1, 2, 2, 1, 0), crowdByStep(listOf(listOf(-60, 0, 0, 0, 0), listOf(0, -70, 0, 0, 0)), 5))

    @Test fun `a rest is a gap, and the way over it is not known`() {
        val levels = List(12) { -60 }
        // 20 m north in each step of 10 s.
        fun way(from: Double) = List(12) { Fix(it * STEP_MS, from + it * 20 / Story.METRES, 8.0, 5f) }
        val scans = listOf(
            Recording(0, 2 * minute, listOf(heard(1, levels), heard(2, levels)), emptyList(), way(10.0)),
            Recording(5 * minute, 2 * minute, listOf(heard(1, levels)), emptyList(), way(10.01)),
        )
        val story = storyOf(scans.asSequence(), 0, 7 * minute)
        assertEquals(minute, story.slot)
        assertEquals(listOf(2, 2, null, null, null, 1, 1), story.devices.take(7))
        assertNull(story.metres[3])
        assertTrue(story.metres[0]!! in 80..120)
        assertEquals(1, story.stops.drop(1).count { !it.joined })
        assertFalse(story.stops[12].joined)
        assertEquals(0.01 * Story.METRES, story.spotOf(Place(10.01, 8.0, 5)).y, 1.0)
    }

    @Test fun `a long walk has wider bars`() = assertEquals(3 * minute, storyOf(emptySequence(), 0, 400 * minute).slot)

    @Test fun `the clock is written about five times`() {
        assertEquals(listOf(0, 30, 60, 90, 120), clockLabels(147) { "$it" }.map { it.first })
        assertEquals(listOf(0, 8, 12), clockLabels(18) { "${it / 6}" }.map { it.first })
        assertEquals(listOf(0, 1, 2), clockLabels(3) { "$it" }.map { it.first })
    }

    @Test fun `each nearness has its own bars, and each kind its drawing`() {
        assertEquals(listOf(5, 4, 3, 2, 1), listOf(-40, -50, -65, -80, -95).map(::barsOf))
        Kind.entries.forEach { kind -> assertTrue(pictureOf(kind).startsWith("M")); groupOf(kind) }
    }
}
