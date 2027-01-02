package uk.co.ekult.around

import org.junit.Assert.assertEquals
import org.junit.Test

class LeavingTest {
    private val minute = 60_000L

    private fun off(passed: Long, byItself: Boolean? = null, paused: Boolean = false) = stepOf(1_000 + passed, null, 1_000, byItself, paused)
    private fun wifi(passed: Long, byItself: Boolean?) = stepOf(1_000 + passed, 1_000, null, byItself, false)

    @Test fun `a short gap in the Wi-Fi is not leaving`() {
        assertEquals(Step.Wait(40_000), off(20_000))
        assertEquals(Step.Begin, off(minute))
    }

    @Test fun `only one walk at a time`() {
        assertEquals(Step.Nothing, off(minute, byItself = true))
        assertEquals(Step.Nothing, off(minute, byItself = false))
    }

    @Test fun `ended by hand, none begins until the next Wi-Fi`() = assertEquals(Step.Nothing, off(10 * minute, paused = true))

    @Test fun `back home only its own walk ends, and not at once`() {
        assertEquals(Step.Wait(minute), wifi(minute, true))
        assertEquals(Step.End, wifi(2 * minute, true))
        assertEquals(Step.Nothing, wifi(2 * minute, false))
        assertEquals(Step.Nothing, wifi(2 * minute, null))
    }
}
