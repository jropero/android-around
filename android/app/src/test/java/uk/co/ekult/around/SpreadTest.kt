package uk.co.ekult.around

import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SpreadTest {
    private val side = 980f
    private fun marks(n: Int) = List(n) { Blip("device $it", farness(-62 - it * 37 % 40), 12f, 200f, first = if (it % 10 == 0) 1 else 0, height = 40f) }
    private fun BlipAt.meets(o: BlipAt) = abs(left - o.left) < 200 && abs(top - o.top) < 40
    private fun sight(name: String?, vararg adverts: String) =
        sightOf(Heard("C0:00:00:00:00:01", AddressKind.STATIC, name, false, true, -90, 0, 0, 1, adverts.map { Advert(it.hexToByteArray()) }, emptyList()), Decoder(Names.NONE), Names.NONE)

    @Test
    fun `the street leaves out what only says that its owner is near`() {
        val near = sight(null, "07ff4c0012020003")
        val named = sight("Keys", "07ff4c0012020003")
        val airTag = sight(null, "07ff4c0012021003")
        val lost = sight(null, "1eff4c00121900" + "ab".repeat(24))
        val all = listOf(near, named, airTag, lost)
        assertEquals(listOf(named, airTag, lost), onStreet(all, null, emptySet()))
        assertEquals(all, onStreet(all, Dot.TAGS, emptySet()))
        assertEquals(all, onStreet(all, null, setOf(near.id)))
    }

    @Test
    fun `a few all have a name, and none covers another`() {
        val places = Spread().place(marks(20), side).values.toList()
        assertTrue(places.all { it.named })
        for (a in places) for (b in places) if (a !== b) assertTrue(!a.meets(b))
    }

    @Test
    fun `in a crowd no dots and no names cover each other, and the first have theirs`() {
        val marks = marks(100)
        val places = Spread().place(marks, side)
        assertEquals(100, places.size)
        val all = places.values.toList()
        for (a in all) for (b in all) if (a !== b) {
            assertTrue(hypot(a.x - b.x, a.y - b.y) >= 20f)
            if (a.named && b.named) assertTrue(!a.meets(b))
        }
        assertTrue(marks.filter { it.first > 0 }.all { places.getValue(it.id).named })
    }

    @Test
    fun `the way to the middle tells the signal`() {
        val marks = marks(60)
        val places = Spread().place(marks, side)
        for (mark in marks) {
            val at = places.getValue(mark.id)
            assertEquals(mark.part * side / 2 * Spread.REACH, hypot(at.x - side / 2, at.y - side / 2), 0.5f)
        }
    }

    @Test
    fun `nothing moves while nothing changes`() {
        val spread = Spread()
        val marks = marks(20)
        val one = spread.place(marks, side)
        val two = spread.place(marks, side)
        for ((id, at) in one) assertEquals(at.x, two.getValue(id).x, 0.5f)
    }

    @Test
    fun `nothing is put where the metres are written`() {
        val taken = Area(600f, 600f, 660f, 640f)
        val marks = marks(40)
        for (at in Spread().place(marks, side, listOf(taken)).values) {
            if (at.named) assertTrue(!taken.meets(Area(at.left, at.top, at.left + 200, at.top + 40)) && !taken.meets(Area(at.x - 12, at.y - 12, at.x + 12, at.y + 12)))
        }
    }

    @Test
    fun `on a full street no dot touches another`() {
        // As in a real moment of 2027-01-01: four groups, most of them weak, some of them large with a ring.
        val counts = listOf(41, 73, 99, 74)
        val sectors = sectorsFor(counts, null)
        val levels = listOf(-72, -76, -80, -84, -86, -88, -90, -91, -92, -93, -94, -95, -96, -97, -98, -100)
        val marks = counts.flatMapIndexed { g, n ->
            List(n) { i ->
                val level = levels[(i * 7 + g) % levels.size]
                val large = i % 20 == 0
                Blip("$g device $i", farness(level), if (large) 27f else 15f * (1.3f - 0.85f * farness(level)) * 0.8f, if (large) 130f else 0f, if (large) 2 else 0, sectors[g], 36f)
            }
        }
        val places = Spread().place(marks, side)
        val touching = marks.indices.sumOf { a ->
            (0 until a).count { b ->
                val (p, q) = places.getValue(marks[a].id) to places.getValue(marks[b].id)
                hypot(p.x - q.x, p.y - q.y) < marks[a].half + marks[b].half
            }
        }
        assertEquals(0, touching)
        for (mark in marks) places.getValue(mark.id).let { at ->
            assertEquals(mark.part * side / 2 * Spread.REACH, hypot(at.x - side / 2, at.y - side / 2), Spread.SHIFT * side / 2 + 0.5f)
        }
    }

    @Test
    fun `a group gets room by its size, and keeps it while little changes`() {
        val one = sectorsFor(listOf(10, 100, 50, 40), null)
        assertTrue(one[1].size > one[2].size && one[0].size > 0.07)
        assertEquals(0.92, one.sumOf { it.size }, 0.001)
        assertSame(one, sectorsFor(listOf(12, 95, 55, 40), one))
        assertTrue(one !== sectorsFor(listOf(10, 20, 50, 140), one))
    }

    @Test
    fun `each stays in its sector`() {
        val marks = List(300) { Blip("device $it", farness(-75 - it % 25), 5f, 0f, sector = Sector(0.0, 0.25), height = 40f) }
        // The first quarter: to the right and below the middle.
        assertTrue(Spread().place(marks, side).values.all { it.x >= side / 2 - 0.5f && it.y >= side / 2 - 0.5f })
    }

    @Test
    fun `a weaker signal is never nearer, and each circle is at its signal`() {
        val all = (-30 downTo -115).map(::farness)
        assertTrue(all.zipWithNext().all { (a, b) -> b >= a })
        for (circle in CIRCLES) assertEquals(circle.part, farness(circle.level), 0.001f)
    }

    @Test
    fun `near ones fill the radar, and the zoom does not go to and fro`() {
        val near = Zoom.on(listOf(-50, -74), null)
        assertEquals(-75, near.circles.last().level)
        assertEquals(1f, near.partOf(-75), 0.001f)
        val wider = Zoom.on(listOf(-50, -76), near)
        assertEquals(-83, wider.circles.last().level)
        assertSame(wider, Zoom.on(listOf(-50, -74), wider))
        assertEquals(-75, Zoom.on(listOf(-50, -70), wider).circles.last().level)
    }

    @Test
    fun `rare is what it certainly is, and common things are not`() {
        // A company number alone is one sign, with the name two.
        assertEquals("wilo", rareTypeOf(sight("Wilo-Test", "05ff8c010102"), Names.NONE)?.id)
        assertNull(rareTypeOf(sight(null, "05ff8c010102"), Names.NONE))
        assertNull(rareTypeOf(sight(null, "07ff4c0012020002"), Names.NONE))
        val types = RareTypes(Names.NONE)
        assertNull(types.of(sight(null, "05ff8c010102")))
        assertEquals("wilo", types.of(sight("Wilo-Test", "05ff8c010102"))?.id)
    }

    @Test
    fun `names in the radar are short`() {
        // Nearby info of an Apple device, which does not say which one it is.
        assertEquals("Apple", radarNameOf(sight(null, "0aff4c0010050102030405")))
        assertEquals("WH-TEST", radarNameOf(sight("LE_WH-TEST")))
        assertEquals("Testo Q1", radarNameOf(sight("[TV] Testo Q1")))
        assertEquals("Wilo pump", radarNameOf(sight("Wilo-Test 40"), speciesOf("wilo")))
        assertEquals("Philips Hue", radarNameOf(sight("Test lamp"), speciesOf("hue")))
        assertEquals("LE", radarNameOf(sight("LE")))
        assertEquals("A very long n…", radarNameOf(sight("A very long name of a lamp")))
    }
}
