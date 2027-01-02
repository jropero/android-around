package uk.co.ekult.around

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class MotionTest {
    /** Every 200 ms, [size] in m/s² around gravity, two steps a second. */
    private fun Motion.steps(from: Long, until: Long, size: Double) {
        for (t in from until until step 200) shake(t, 0f, 0f, (9.81 + size * sin(2 * PI * 1.9 * t / 1000)).toFloat())
    }

    @Test fun walkingByGps() {
        val motion = Motion(0)
        for (s in 1..20L) motion.fix(s * 1000, 1.1f, 12f)
        assertEquals(20_000L, motion.movedAt)
        for (s in 21..200L) motion.fix(s * 1000, 0f, 12f)
        assertTrue(motion.movedAt!! < 27_000)
        assertTrue(motion.stillFor(200_000) > 170_000)
    }

    @Test fun oneJumpOfGpsOrABadPositionIsNotMoving() {
        val motion = Motion(0)
        for (s in 1..60L) motion.fix(s * 1000, if (s == 30L) 9f else 0f, 12f)
        for (s in 61..90L) motion.fix(s * 1000, 3f, 90f)
        for (s in 91..120L) motion.fix(s * 1000, null, 12f)
        assertNull(motion.movedAt)
        assertEquals(120_000, motion.stillFor(120_000))
    }

    @Test fun stepsWithoutGps() {
        val motion = Motion(0)
        motion.steps(0, 30_000, 2.5)
        assertNotNull(motion.movedAt)
    }

    @Test fun sittingWithThePhoneInTheHand() {
        val motion = Motion(0)
        motion.steps(0, 60_000, 0.4)
        // Taken out of the pocket.
        motion.steps(60_000, 67_000, 5.0)
        motion.steps(67_000, 120_000, 0.2)
        assertNull(motion.movedAt)
    }

    @Test fun shakesWithAHoleBetweenThemDoNotAddUp() {
        val motion = Motion(0)
        for (i in 0..5L) motion.steps(i * 60_000, i * 60_000 + 6_000, 3.0)
        assertNull(motion.movedAt)
    }
}
