package uk.co.ekult.around

import java.io.File
import java.util.zip.GZIPInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The way here is in the middle of the sea. */
class RouteTest {
    /** North by [metres] at each time. */
    private fun way(vararg metres: Pair<Long, Int>, accuracy: Float = 5f) = Route(metres.map { (t, m) -> Fix(t, 10.0 + m / 111_320.0, -30.0, accuracy) })

    @Test fun walkingCountsTremblingDoesNot() {
        assertEquals(300, way(0L to 0, 5_000L to 100, 10_000L to 200, 15_000L to 300).metres, 2)
        assertEquals(0, way(0L to 0, 5_000L to 4, 10_000L to 0, 15_000L to 5).metres)
        assertTrue(way(0L to 0, 5_000L to 500, accuracy = 90f).spots.isEmpty())
    }

    private fun assertEquals(expected: Int, actual: Int, within: Int) = assertTrue("$actual", actual in expected - within..expected + within)

    @Test fun whoWentAlong() {
        val route = way(5_000L to 0, 15_000L to 100, 25_000L to 200)
        assertEquals(200, route.span(listOf(-60, 0, -60))!!, 2)
        assertEquals(0, route.span(listOf(0, -60, 0))!!)
        assertNull(way().span(listOf(-60)))
        assertNull(route.spotAt(200_000))
    }

    @Test fun aStrongSenderThatStandsStillDoesNotGoAlong() {
        fun sight(vararg levels: Int) = Sight("a", Meaning(Kind.SILENT, "x"), null, null, false, false, -60, 0, 0, 1, null, emptyList(), false, AddressKind.STATIC, 1, levels.toList())
        val route = way(5_000L to 0, 15_000L to 100, 25_000L to 200)
        // Heard from both sides, but only loud when passing it.
        assertFalse(wentAlong(sight(-92, -60, -92), route))
        assertTrue(wentAlong(sight(-70, -92, -72), route))
        assertFalse(wentAlong(sight(-70, -70, -70), null))
    }

    @Test fun roughDistancesGrow() {
        assertEquals("about 1 m", distanceText(-55))
        assertEquals("about 3 to 11 m", distanceText(-80))
        assertTrue(roughMetres(-95).last > roughMetres(-80).last)
    }

    @Test fun closerOrAway() {
        val far = List<Int?>(40) { -90 }
        val near = List<Int?>(20) { -70 }
        assertEquals(Trend.CLOSER, trendOf(far + near))
        assertEquals(Trend.AWAY, trendOf(List<Int?>(40) { -70 } + List(20) { -90 }))
        assertNull(trendOf(far))
        assertNull(trendOf(far + List(20) { null }))
    }

    @Test fun theLogWritesWhatRepeatsOnce() {
        val file = File.createTempFile("log", ".gz")
        val log = RawLog(file, 1000)
        log.packet(5, listOf("C0:00", "STATIC"), "0201".unhex(), -60)
        log.packet(9, listOf("C0:00", "STATIC"), "0201".unhex(), -61)
        log.point(7, "00:11", -50, listOf("My\tnet"))
        log.point(7, "00:11", -50, listOf("My\tnet"))
        log.close()
        val end = System.currentTimeMillis() + 5_000
        var lines = emptyList<String>()
        while (lines.size < 7 && System.currentTimeMillis() < end) {
            Thread.sleep(20)
            lines = runCatching { GZIPInputStream(file.inputStream()).bufferedReader().readLines() }.getOrDefault(emptyList())
        }
        file.delete()
        assertEquals(
            listOf("# around 1 started 1000", "A\t1\tC0:00\tSTATIC", "D\t2\t0201", "b\t5\t1\t2\t-60", "b\t9\t1\t2\t-61", "W\t3\t00:11\tMy net", "w\t7\t3\t-50"), lines,
        )
    }
}
