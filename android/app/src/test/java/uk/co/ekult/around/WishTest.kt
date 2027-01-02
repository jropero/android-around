package uk.co.ekult.around

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WishTest {
    @Test fun `each thing is read once, as fast as the fastest wants it`() {
        val walk = Wish(gps = true, sensors = mapOf(1 to 200_000, 2 to 1_000_000), askMs = 10_000)
        val page = Wish(sensors = mapOf(2 to 66_667), askMs = 2_000)
        assertEquals(Wish(true, mapOf(1 to 200_000, 2 to 66_667), 2_000), listOf(walk, page).together())
    }

    @Test fun `nobody wants anything`() = assertEquals(Wish(), emptyList<Wish>().together())

    @Test fun `a scan is not asked more often because a page is open`() {
        val asked = (0L..60_000L step 2_000).fold(listOf<Long>()) { all, now -> if (isDue(now, all.lastOrNull(), 10_000)) all + now else all }
        assertEquals(listOf(0L, 10_000L, 20_000L, 30_000L, 40_000L, 50_000L, 60_000L), asked)
        assertTrue(isDue(5, null, 10_000))
        assertFalse(isDue(1_000, 0, 2_000))
    }
}
