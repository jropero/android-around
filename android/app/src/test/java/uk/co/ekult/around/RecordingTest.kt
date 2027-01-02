package uk.co.ekult.around

import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingTest {
    private val day = 24 * 3_600_000L
    private val recording = Recording(
        1_000_000, LISTEN_MS,
        listOf(Heard("C0:11:22:33:44:55", AddressKind.STATIC, "Lamp", false, true, -60, 5, 900, 7, listOf(Advert("020106".unhex())), emptyList(), 0b101, listOf(-60, 0, -70))),
        listOf(Point("Home", "00:11:22:33:44:50", -50, 2437, 6, "[ESS]", listOf(11 to "0e008000".unhex()))),
    )

    @Test fun comesBackAsItWas() {
        val read = recordingOf(recording.toText())!!
        val lamp = read.heard.single()
        assertEquals("Lamp", lamp.name)
        assertEquals(0b101, lamp.minutes)
        assertEquals(listOf(-60, 0, -70), lamp.levels)
        assertEquals("020106", lamp.adverts.single().bytes.hex())
        assertEquals(Load(14, 50), loadOf(read.points.single()))
    }

    @Test fun notIfBroken() {
        assertNotNull(recordingOf(recording.toText()))
        assertNull(recordingOf(recording.toText().dropLast(9)))
    }

    @Test fun allOfThemNewestFirst() {
        val names = listOf("${2 * day}-600000-5.json", "${7 * day}-60000-3.json", "${7 * day}-120000-4.json", "${day / 2}-600000-9.json", "new", "x-1-2.json")
        assertEquals(listOf(Kept(7 * day, 120_000, 4), Kept(2 * day, 600_000, 5), Kept(day / 2, 600_000, 9)), keptOf(names))
        assertEquals(recording.kept, Kept.of(recording.kept.file))
    }

    @Test fun neverTheOnlyCopyOfAScan() {
        val names = listOf("100-600000-5.json", "200-60000-3.json", "200-120000-4.json.gz", "300-600000-9.json", "300-600000-9.json.gz", "100.log.gz", "new", "other")
        assertEquals(listOf("200-60000-3.json", "new"), leftOver(names, keptOf(names)))
    }

    @Test fun compressedWithEveryByte() {
        val folder = Files.createTempDirectory("scans").toFile()
        try {
            val kept = recording.kept
            val old = File(folder, kept.plain).apply { writeText(recording.toText()) }
            assertEquals(recording.toText(), savedText(folder, kept))
            assertTrue(pack(folder, kept.plain))
            assertEquals(listOf(kept.file), folder.list()!!.toList())
            assertEquals(recording.toText(), savedText(folder, kept))
            // Cut off after the new one was in its place: only the old one goes.
            old.writeText(recording.toText())
            assertTrue(pack(folder, kept.plain))
            assertFalse(old.exists())
            // One that is damaged never takes the place of the old one.
            old.writeText(recording.toText())
            File(folder, kept.file).writeBytes(byteArrayOf(1, 2, 3))
            assertFalse(pack(folder, kept.plain))
            assertTrue(old.exists())
            assertEquals(recording.toText(), savedText(folder, kept))
        } finally {
            folder.deleteRecursively()
        }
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
