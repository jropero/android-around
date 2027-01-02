package uk.co.ekult.around

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** All devices, networks and scans here are invented. */
class GameTest {
    private val zone = ZoneId.systemDefault()
    private val names = Names(emptyMap(), emptyMap(), emptyMap())
    private val decoder = Decoder(names)
    private fun at(day: Int, hour: Int, minute: Int = 0) = LocalDateTime.of(2026, 6, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun sight(address: String, name: String? = null, kind: AddressKind = AddressKind.STATIC, advert: String = "020106") =
        sightOf(Heard(address, kind, name, false, false, -70, 0, 0, 1, listOf(Advert(advert.unhex())), emptyList()), decoder, names)
    private fun point(name: String, bssid: String) = Point(name, bssid, -60, 2437, 6, "[ESS]")
    private val home = listOf(point("Home", "02:00:00:00:00:01"), point("Next door", "02:00:00:00:00:02"))
    /** Known since the day before. */
    private val book = Guestbook().with(at(1, 8), listOf(sight("C0:00:00:00:00:01", "Lamp")), home)

    @Test fun nobodyIsNewAtANewPlace() {
        assertTrue(book.guests.isEmpty())
        assertTrue(book.with(at(1, 9), listOf(sight("C0:00:00:00:00:02", "Speaker")), home).guests.isEmpty())
        val away = listOf(point("Cafe", "02:00:00:00:00:09"))
        assertTrue(book.with(at(2, 9), listOf(sight("C0:00:00:00:00:02", "Speaker")), away).guests.isEmpty())
    }

    @Test fun aNewcomerIsToldOnce() {
        val two = listOf(sight("C0:00:00:00:00:02", "Speaker"), sight("C0:00:00:00:00:03", "Speaker"), sight("C0:00:00:00:00:01", "Lamp"))
        val one = book.with(at(2, 9), two, home).with(at(2, 10), two, home + point("New box", "02:00:00:00:00:03"))
        assertEquals(listOf("Speaker", "New box"), one.guests.map { it.name })
        assertEquals(2, one.known[one.guests.first().key]!!.times)
        assertEquals(one, one.with(at(2, 10), two, home))
    }

    @Test fun whoHidesIsNoNewcomer() {
        val hiding = sight("40:00:00:00:00:01", kind = AddressKind.CHANGING)
        val finder = sight("C0:00:00:00:00:04", advert = "07ff4c0012020003")
        val body = sight("C0:00:00:00:00:05", "Meter", advert = "03030818")
        val maker = sight("C0:00:00:00:00:06", "Phonak left")
        assertTrue(book.with(at(2, 9), listOf(hiding, finder, body, maker), home).guests.isEmpty())
    }

    @Test fun withoutNetworksThePlaceIsTheSame() {
        val some = listOf(sight("C0:00:00:00:00:02", "Speaker"))
        val there = book.with(at(2, 9), emptyList(), home)
        assertEquals(1, there.with(at(2, 9, 5), some, emptyList()).guests.size)
        assertEquals(0, there.with(at(2, 12), some, emptyList()).guests.size)
    }

    private fun day(date: String, vararg finds: Pair<String, Long>) = DayTally(date, finds = finds.associate { (id, at) -> id to DayCatch(at, true, 1, 1) })
    private fun guest(at: Long, name: String) = Guest(at, "n$name", Kind.HOME, "Lamp", name)

    @Test fun aNightBelongsToTheMorning() {
        val album = Album(emptyList(), listOf(day("2026-06-02", "wilo" to at(2, 23)), day("2026-06-03", "hilti" to at(3, 12))))
        val all = watchesOf(album, listOf(guest(at(3, 2), "Lamp")), listOf(at(2, 12), at(2, 23), at(3, 2), at(3, 12)), zone)
        assertEquals(listOf(false to 3, true to 3, false to 2), all.map { it.night to it.date.dayOfMonth })
        assertEquals(listOf("wilo"), all[1].fresh.map { it.id })
        assertEquals(1, all[1].guests.size)
        assertEquals(2, all[1].scans.size)
        assertTrue(all[2].isQuiet)
        assertEquals(LocalDate.of(2026, 6, 3), all[0].date)
    }

    @Test fun theNightIsToldInTheMorning() {
        val fresh = listOf(at(2, 23) to speciesOf("wilo")!!)
        assertNull(tellOf(fresh, emptyList(), at(2, 20), at(3, 2), hidden = false))
        val morning = tellOf(fresh, listOf(guest(at(3, 2), "Mara's lamp")), at(2, 20), at(3, 7), hidden = true)!!
        assertEquals("While you slept: a new type and a newcomer", morning.title)
        assertEquals("Wilo pump, Lamp", morning.text)
        assertFalse(morning.loud)
        assertNull(tellOf(fresh, emptyList(), at(3, 7), at(3, 8), hidden = false))
        assertTrue(tellOf(listOf(at(3, 12) to speciesOf("wilo")!!), emptyList(), at(3, 7), at(3, 12), hidden = false)!!.loud)
        assertFalse(tellOf(emptyList(), listOf(guest(at(3, 12), "Lamp")), at(3, 7), at(3, 12), hidden = false)!!.loud)
    }

    private fun haul(at: Long, vararg finds: String, addresses: Int = 50, walked: Int = 0) = Haul(at, LISTEN_MS, walked, 0, addresses, 1, 1, finds.map { Catch(it, true, 1) })

    @Test fun ranks() {
        assertEquals(Rank.BEGINNER, Rank.of(0))
        assertEquals(Rank.LISTENER, Rank.of(150))
        assertTrue(Rank.entries.last().from < pointsOf(SPECIES))
        assertEquals(70, pointsOf(listOf(speciesOf("apple")!!, speciesOf("hilti")!!)))
    }

    @Test fun theWantedStayForTheWeek() {
        val before = Album(listOf(haul(at(1, 9), "apple")))
        // 8 June 2026 is a Monday.
        val week = wantedAt(at(8, 10), before, zone)
        assertEquals(3, week.size)
        assertTrue(week.all { whereOf(it.species) != null && it.species.family != Family.HOME && it.species.grade < Grade.LEGENDARY && it.caught == null })
        val one = week.first().species.id
        val after = Album(listOf(haul(at(1, 9), "apple"), haul(at(10, 9), one)))
        val later = wantedAt(at(14, 20), after, zone)
        assertEquals(week.map { it.species }, later.map { it.species })
        assertEquals(at(10, 9), later.first().caught)
        assertTrue(wantedAt(at(15, 1), after, zone).none { it.species.id == one })
        assertNotNull(medalsOf(after, emptyList(), at(15, 1), zone).first { it.name == "on the list" }.at)
        assertNull(medalsOf(before, emptyList(), at(15, 1), zone).first { it.name == "on the list" }.at)
    }

    @Test fun everyMedalHasAPicture() {
        val all = medalsOf(Album(emptyList()), emptyList(), at(3, 1), zone)
        assertEquals(emptyList<String>(), all.filter { pictureOf(it).isEmpty() }.map { it.name })
        assertEquals(all.size, all.map { pictureOf(it) }.toSet().size)
    }

    @Test fun medals() {
        val album = Album(listOf(haul(at(1, 9), "apple", "wep", walked = 3000), haul(at(1, 10), "drone", addresses = 1200, walked = 2500)), listOf(day("2026-06-02", "wilo" to at(2, 23))))
        val won = medalsOf(album, outingsOf(album, emptyList(), zone), at(3, 1), zone).filter { it.at != null }.associate { it.name to it.at }
        assertEquals(
            mapOf("first very rare" to at(1, 9), "first legendary" to at(1, 10), "by itself" to at(2, 23), "night shift" to at(2, 23), "5 km" to at(1, 10), "in the crowd" to at(1, 10), "living fossil" to at(1, 9)), won,
        )
    }
}
