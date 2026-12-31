package uk.co.ekult.around

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class RecordingTest {
    private val day = 24 * 3_600_000L
    private val recording = Recording(
        1_000_000, LISTEN_MS,
        listOf(Heard("C0:11:22:33:44:55", AddressKind.STATIC, "Lamp", false, true, -60, 5, 900, 7, listOf(Advert("020106".unhex())), emptyList(), 0b101, listOf(-60, 0, -70))),
        listOf(Point("Home", "00:11:22:33:44:50", -50, 2437, 6, "[ESS]", listOf(11 to "0e008000".unhex()))),
    )

    @Test fun comesBackAsItWas() {
        val read = recordingOf(recording.toText(), 1_000_000 + day)!!
        val lamp = read.heard.single()
        assertEquals("Lamp", lamp.name)
        assertEquals(0b101, lamp.minutes)
        assertEquals(listOf(-60, 0, -70), lamp.levels)
        assertEquals("020106", lamp.adverts.single().bytes.hex())
        assertEquals(Load(14, 50), loadOf(read.points.single()))
    }

    @Test fun notAfterEightWeeksNorIfBroken() {
        assertNotNull(recordingOf(recording.toText(), 1_000_000 + 56 * day))
        assertNull(recordingOf(recording.toText(), 1_000_001 + 56 * day))
        assertNull(recordingOf(recording.toText().dropLast(9), 1_000_000))
    }

    @Test fun allOfTheLastEightWeeksNewestFirst() {
        val now = 57 * day
        val names = listOf("${2 * day}-600000-5.json", "${7 * day}-60000-3.json", "${7 * day}-120000-4.json", "${day / 2}-600000-9.json", "new", "x-1-2.json")
        assertEquals(listOf(Kept(7 * day, 120_000, 4), Kept(2 * day, 600_000, 5)), keptOf(names, now))
        assertEquals(recording.kept, Kept.of(recording.kept.file))
    }

    @Test fun anotherDayAtAboutTheSameTime() {
        fun scan(date: Int, hour: Int) = Kept(LocalDateTime.of(2026, 6, date, hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), 600_000, 1)
        val all = listOf(scan(1, 8), scan(1, 18), scan(2, 17))
        assertEquals(scan(1, 18), all.nearestOn(LocalDate.of(2026, 6, 1), scan(2, 17)))
        assertNull(all.nearestOn(LocalDate.of(2026, 6, 3), scan(2, 17)))
    }

    @Test fun minutes() {
        assertEquals(10, minutesIn(LISTEN_MS + 900))
        assertEquals(1, minutesIn(4_000))
        assertEquals(3, minutesIn(170_000))
    }
}
