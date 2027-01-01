package uk.co.ekult.around

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FilmTest {
    private fun sight(id: String, levels: List<Int>, tag: Boolean = false) = Sight(
        id, Meaning(if (tag) Kind.LOST else Kind.SILENT, "x", airTag = tag), null, null, false, false, levels.filter { it != 0 }.max(), 0, 100_000, 1, null, emptyList(), false,
        AddressKind.CHANGING, 1, levels,
    )
    private fun scan(steps: Int, vararg sights: Sight, raw: Raw? = null) = Around(at = steps * STEP_MS, sights = sights.toList(), recorded = true, raw = raw)

    @Test fun readsTheLog() {
        val raw = rawOf(sequenceOf(
            "# around 1\tstarted 0", "A\t1\tAA:00\tPUBLIC\t\t", "D\t2\t0201", "b\t100\t1\t2\t-60", "b\t1900\t1\t2\t-70", "b\t4000\t1\t2\t-80",
            "g\t12000\t1.0\t2.0\t5.0\t0\t1.2\t0", "g\t22000\t1.0\t2.0\t90.0\t0\t1.2\t0", "b\t9",
        ))
        val levels = raw.levels.getValue("AA:00")
        assertEquals(-65f, levels[0], 0.01f)
        assertTrue(levels[1].isNaN())
        assertEquals(-80f, levels[2], 0.01f)
        // A bad position says nothing about the pace.
        assertEquals(listOf(null, 1.2f, null), raw.pace.take(3))
    }

    @Test fun showsTheSameAsTheListsWhenStopped() {
        val whole = scan(8, sight("a", List(8) { -60 }), sight("b", listOf(0, 0, -70, 0, 0, 0, 0, 0), tag = true))
        val film = Film(whole)
        for (step in 0 until 8) {
            val sights = whole.at(step).sights
            assertEquals(sights.size, film.present[step])
            assertEquals(sights.size.toFloat(), film.presentAt(Film.restAt(step)), 0.001f)
            assertEquals(sights.count { it.meaning.kind == Kind.LOST }.toFloat(), film.countAt(Group.AWAY, Film.restAt(step)), 0.001f)
        }
        assertEquals(listOf(0, 0, 1, 0, 0, 0, 0, 0), film.came)
        assertEquals("x", film.examples(Group.AWAY, 3))
        assertEquals("", film.examples(Group.AWAY, 7))
    }

    @Test fun whoCameAndWhoWent() {
        fun from(id: String, range: IntRange, name: String? = null, tag: Boolean = false) = sight(id, List(20) { if (it in range) -60 else 0 }, tag).let {
            Sight(id, it.meaning, name, null, false, false, it.level, 0, 0, 1, null, emptyList(), false, it.addressKind, 1, it.levels)
        }
        // "b" is silent for a while in between: it neither goes nor comes again.
        val b = sight("b", List(20) { if (it in 5..6 || it in 12..19) -60 else 0 })
        val film = Film(scan(20, from("a", 0..19), b, from("c", 5..6), from("d", 6..6, "Lamp"), from("t", 6..8, tag = true)))
        assertEquals(emptyList<Passing>(), film.passingsAt(4))
        assertEquals(listOf(Passing(5, true, "x", 2, null, false)), film.passingsAt(5))
        // The one with a name was chosen first, then the one without its owner; a new step goes on top.
        assertEquals(listOf("x away", "Lamp", "x"), film.passingsAt(6).map { it.text })
        assertEquals(listOf(6, 6, 5), film.passingsAt(8).map { it.step })
        // Heard last in step 6, and still counted as there in the two after it. "b" does not come twice.
        assertEquals(listOf(11, 9, 9, 6, 6), film.passingsAt(19).map { it.step })
        assertEquals(listOf(false, false, false, true, true), film.passingsAt(19).map { it.came })
        assertEquals(listOf(0, 2, 4, 4, 2, 0), listOf(4, 5, 6, 7, 8, 9).map { film.newLately[it] })
        assertEquals(listOf(0, 2, 2, 3, 1, 1, 0), listOf(8, 9, 10, 11, 12, 13, 14).map { film.goneLately[it] })
    }

    @Test fun onlyAsManyAsCanBeRead() {
        val many = List(9) { i -> sight("n$i", List(20) { if (it >= 3) -60 - i else 0 }).let { Sight(it.id, it.meaning, "N$i", null, false, false, it.level, 0, 0, 1, null, emptyList(), false, it.addressKind, 1, it.levels) } }
        val film = Film(scan(20, sight("a", List(20) { -60 }), *many.toTypedArray()))
        assertEquals(listOf("N1", "N0"), film.passingsAt(3).map { it.text })
        assertEquals(9, film.newLately[3])
    }

    @Test fun everyKindIsInOneTile() = Kind.entries.forEach { kind -> assertEquals(kind.name, 1, Group.entries.count { kind in it.kinds }) }

    @Test fun networksStayBetweenTwoLists() {
        val whole = scan(8, sight("a", List(8) { -60 })).copy(points = listOf(Point("Home", "00:11:22:33:44:50", -70, 2437, 6, "[ESS]", levels = listOf(0, -70, 0, 0, 0, 0, 0, 0))))
        val film = Film(whole)
        assertEquals(listOf(null, 1, 1, 1, 1, null, null, null), film.networks)
        assertEquals("1 without a password", film.examples(Group.WIFI, 2))
        assertEquals("not known at this moment", film.examples(Group.WIFI, 0))
    }

    @Test fun theNearestDoesNotChangeAllTheTime() {
        // They take turns by a little: the first one stays. Later the other is clearly nearer.
        val a = sight("a", List(20) { if (it % 2 == 0) -62 else -64 })
        val b = sight("b", List(20) { if (it >= 12) -40 else if (it % 2 == 0) -64 else -62 })
        val nearest = Film(scan(20, a, b)).nearest.map { it?.id }
        assertEquals(1, nearest.zipWithNext().count { (x, y) -> x != y })
        assertEquals("b", nearest.last())
    }

    @Test fun captionsHaveTimeToBeRead() {
        val many = List(12) { sight("n$it", List(40) { step -> if (step in 20..24) -70 else 0 }) }
        val film = Film(scan(40, sight("a", List(40) { -60 }), sight("t", List(40) { if (it == 10) -80 else 0 }, tag = true), *many.toTypedArray()))
        assertEquals(KeyMoment(10, "an AirTag away from its owner", true), film.captionAt(12))
        assertEquals("the most at once: 13 devices", film.captionAt(20).text)
        assertEquals("the end: 14 addresses heard in all", film.captionAt(39).text)
        val starts = (1 until 39).filter { film.captionAt(it) != film.captionAt(it - 1) }
        assertTrue(starts.zipWithNext().all { (x, y) -> y - x >= 4 })
    }

    @Test fun oneStepIsEnough() {
        val film = Film(scan(1, sight("a", listOf(-60))))
        assertEquals("it begins, with 1 around you", film.captionAt(0).text)
        assertNull(film.paceText(0))
        assertFalse(film.movedIn(0))
    }
}
