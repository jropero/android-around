package uk.co.ekult.around

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WalkTest {
    private val minute = 60_000L
    private val walk = Walk(at = 0, parts = listOf(0, 10 * minute, 40 * minute), seen = 45 * minute)
    private val kept = listOf(Kept(40 * minute, 5 * minute, 3), Kept(30 * minute, 9 * minute, 8), Kept(10 * minute, 6 * minute, 2), Kept(0, 10 * minute + 5, 1))

    @Test fun onlyItsOwnScansInTheirOrder() = assertEquals(listOf(1, 2, 3), walk.scans(kept).map { it.devices })

    @Test fun aChangeOfScanIsNotARest() = assertEquals(listOf(24 * minute), restsOf(walk.scans(kept)))

    @Test fun theFilmGoesOnWithTheNextOne() {
        val walks = listOf(walk)
        assertEquals(10 * minute, walks.after(0, kept)?.at)
        assertEquals(40 * minute, walks.after(10 * minute, kept)?.at)
        assertNull(walks.after(40 * minute, kept))
        // Not part of a walk.
        assertNull(walks.after(30 * minute, kept))
    }

    @Test fun forgotten() {
        assertFalse(walk.isForgotten(walk.seen + WALK_ENDS_MS))
        assertTrue(walk.isForgotten(walk.seen + WALK_ENDS_MS + 1))
    }
}
