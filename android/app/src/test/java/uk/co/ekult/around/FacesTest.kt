package uk.co.ekult.around

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Invented devices only. */
class FacesTest {
    private fun sight(id: String, name: String?, level: Int, first: Long = 0, kind: Kind = Kind.SCREEN, tag: Boolean = false) =
        Sight(id, Meaning(kind, "TV", airTag = tag), name, id, false, false, level, first, 100_000, 3, null, emptyList(), name != null, AddressKind.PUBLIC)

    private fun texts(faces: List<Face>) = faces.map { it.text }

    @Test fun `the nearest comes first, and who just turned up only after a while`() {
        val sights = listOf(sight("a", "Lamp", -80), sight("b", "Radio", -50), sight("c", null, -60, first = 90_000))
        assertEquals(listOf("nearest: Radio, TV…", "just turned up: TV", "2 say their name, 1 hide who they are"), texts(aroundFaces(Around(at = 100_000, since = 0, sights = sights))))
        assertTrue(texts(aroundFaces(Around(at = 100_000, since = 70_000, sights = sights))).none { it.startsWith("just") })
        assertEquals(listOf("listening…"), texts(aroundFaces(Around())))
    }

    @Test fun `tags away from their owner stand out`() {
        assertEquals("none heard now", tagFaces(Around()).single().text)
        val faces = tagFaces(Around(sights = listOf(sight("a", null, -60, kind = Kind.LOST, tag = true), sight("b", null, -90, kind = Kind.FINDABLE, tag = true))))
        assertEquals(listOf("1 away from its owner", "1 probable, with the owner near", "the nearest: near"), texts(faces))
        assertTrue(faces.first().strong)
    }

    @Test fun `a group says its nearest, and a drone before all`() {
        assertEquals(listOf("none now"), texts(groupFaces(emptyList())))
        assertEquals(listOf("Flyer", "Lamp"), texts(groupFaces(listOf(sight("a", "Lamp", -40), sight("b", "Flyer", -90, kind = Kind.DRONE)))))
    }

    @Test fun `a record does not say its unit twice`() {
        assertEquals("most satellites: 37", recordFace(Record(Feat.SKY, 37.0, 0, null, null)).text)
        assertEquals("fastest: 35 km/h", recordFace(Record(Feat.SPEED, 35.0, 0, null, null)).text)
    }

    @Test fun `more of a kind makes its tile larger, in a block that stays`() {
        val sizes = kindSizes(mapOf(Group.APPLE to 300, Group.SCREENS to 2))
        assertEquals(1f, sizes.sumOf { it.first.toDouble() }.toFloat(), 0.001f)
        sizes.forEach { (_, wide) -> assertEquals(1f, wide.sum(), 0.001f) }
        assertTrue(sizes[0].first > 0.5f && sizes[0].second[0] > 0.69f)
        assertTrue(sizes.all { (high, wide) -> high > 0.23f && wide.all { it > 0.24f } })
        assertEquals(1f / 3, kindSizes(emptyMap())[0].first, 0.001f)
    }

    @Test fun `satellites that are not heard do not count as heard`() {
        val sky = listOf(Satellite("GPS", 0.0, 40.0, 10.0, false, 1), Satellite("GPS", 0.0, 50.0, 20.0, false, 2))
        assertEquals(listOf("Nothing heard yet", "of 2 above you"), skyFaces(sky).map { it.text })
        assertTrue(skyFaces(sky + Satellite("Galileo", 38.0, 50.0, 90.0, true, 3)).any { it.text == "1 Galileo" })
    }

    @Test fun `the newest answer of the antennas takes the place of the one before`() {
        var time = 0L
        val newest = Newest { time }
        fun cell(serving: Boolean, power: Int) = "CellInfoLte:{mRegistered=${if (serving) "YES" else "NO"} CellIdentityLte:{ mCi=1 mPci=2 mEarfcn=6300 mAlphaLong=Example mAlphaShort=Example } CellSignalStrengthLte: rssi=-90 rsrp=$power rsrq=-10}"
        newest.line("c", 0L, cell(true, -100))
        newest.line("c", 0L, cell(false, -110))
        assertEquals(2, newest.cells.value.size)
        assertEquals(listOf("fair signal", "Example 800 MHz", "1 other heard"), antennaFaces(newest.cells.value, null, emptyList()).map { it.text.replace(Regex("\\d+ MHz"), "800 MHz") })
        time = 10_000
        newest.line("c", 10_000L, cell(true, -80))
        assertEquals(listOf(-80), newest.cells.value.map { it.power })
        newest.line("a", 1L, 0f, 0f, 9.8f)
        assertEquals(5, powerBars(-80))
    }

    @Test fun `the kind that calls most is quoted`() {
        val talk = Talk(4.0, listOf(Talker("a", listOf(1, 2, 3), 3, 1), Talker("b", listOf(1), 1, 1)), 4, 50)
        assertEquals(listOf("from 2 devices", "“${Kind.SCREEN.call}”", "50 % say nothing new"), talkFaces(talk, mapOf("a" to Kind.SCREEN, "b" to Kind.APPLE)).map { it.text })
    }
}
