package uk.co.ekult.around

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** All numbers here are invented. */
class StatsTest {
    private fun at(day: Int, hour: Int, minute: Int = 0) = LocalDateTime.of(2026, 6, day, hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private fun short(at: Long, addresses: Int, vararg finds: Pair<String, Boolean>) = Short(at, Tally(addresses = addresses, kinds = mapOf("APPLE" to addresses)), finds.map { (id, sure) -> Catch(id, sure, 1) })

    @Test fun talliesAddUp() {
        val sum = Tally(3, 1, kinds = mapOf("A" to 1, "B" to 2)) + Tally(4, 1, kinds = mapOf("B" to 4))
        assertEquals(7, sum.addresses)
        assertEquals(mapOf("A" to 1, "B" to 6), sum.kinds)
    }

    @Test fun countsWhatIsThere() {
        val points = listOf(
            Point("Home", "00:11:22:33:44:50", -50, 2437, 4, "[WPA2-PSK-CCMP][ESS]", listOf(11 to "0200cc00".unhex())),
            Point("Home", "00:11:22:33:44:51", -60, 5180, 6, "[WPA2-PSK-CCMP][ESS]"), Point("Cafe", "00:AA:22:33:44:50", -70, 2412, null, "[ESS]"),
        )
        val tally = tallyOf(emptyList(), points) { if (it.startsWith("00:11")) "Acme" else null }
        assertEquals(2, tally.boxes)
        assertEquals(mapOf("PASSWORD" to 1, "OPEN" to 1), tally.guards)
        assertEquals(mapOf("Wi-Fi 6" to 1, "older or unknown" to 1), tally.waves)
        assertEquals(mapOf("2.4 GHz" to 2, "5 GHz" to 1), tally.bands)
        assertEquals(mapOf("CROWDED" to 1), tally.traffic)
        assertEquals(mapOf("Acme" to 1), tally.boxMakers)
        assertEquals(2, tally.connected)
    }

    @Test fun shortScansByHourAndDay() {
        // 1 June 2026 is a Monday.
        val days = listOf(short(at(1, 8), 10), short(at(1, 8, 5), 20), short(at(2, 9), 6)).fold(emptyList<DayTally>()) { all, one -> all.with(one) }
        assertEquals(2, days.size)
        assertEquals(15.0, hoursOf(days)[8]!!, 0.01)
        assertEquals(6.0, hoursOf(days)[9]!!, 0.01)
        assertNull(hoursOf(days)[10])
        assertEquals(listOf(15.0, 6.0, null, null, null, null, null), weekOf(days))
    }

    @Test fun aTypeOfADayIsCaughtWhenItIsCertain() {
        val days = listOf(short(at(1, 8), 1, "wilo" to false), short(at(1, 9), 1, "wilo" to true), short(at(1, 10), 1, "wilo" to false)).fold(emptyList<DayTally>()) { all, one -> all.with(one) }
        val album = Album(emptyList(), days)
        val wilo = speciesOf("wilo")!!
        assertEquals(at(1, 9), album.firstOf(wilo)!!.at)
        assertEquals(3, album.of(wilo).single().scans)
        assertEquals(3, album.shortScans)
        assertNull(album.outThere)
    }

    @Test fun aDayIsReadAgainWithNewRules() {
        val place = Place(10.0, -30.0, 5)
        val old = DayTally("2026-06-01", scans = 2, sum = Tally(addresses = 9), finds = mapOf("apple" to DayCatch(at(1, 8), true, 2, 1)))
        assertEquals(1, old.rules)
        val shorts = listOf(Short(at(1, 9), Tally(addresses = 3), listOf(Catch("pokemon", true, 1, place))), Short(at(1, 8), Tally(addresses = 4), listOf(Catch("pokemon", true, 1))))
        val new = old.readAgain(shorts)
        assertEquals(setOf("pokemon"), new.finds.keys)
        assertEquals(at(1, 8), new.finds["pokemon"]!!.at)
        assertEquals(place, new.finds["pokemon"]!!.place)
        assertEquals(place, Album(emptyList(), listOf(new)).of(speciesOf("pokemon")!!).single().place)
        assertEquals(RULES, new.rules)
        assertEquals(7, new.sum.addresses)
        assertEquals(2, new.scans)
        // One of them is gone: the sums stay.
        assertEquals(9, old.readAgain(shorts.take(1)).sum.addresses)
        assertEquals(setOf("apple", "pokemon"), old.readAgain(shorts.take(1)).finds.keys)
        // A new day needs no second reading.
        assertEquals(RULES, emptyList<DayTally>().with(shorts.first()).single().rules)
    }

    @Test fun aDayKeepsItsLedgerForGood() {
        val one = Short(at(1, 8), Tally(), emptyList(), Ledger(scans = 1, states = 1, screensOn = 1, networks = mapOf("wifi" to 1)))
        val two = Short(at(1, 8, 5), Tally(), emptyList(), Ledger(scans = 1, states = 1, charging = 1, networks = mapOf("wifi" to 1)))
        val day = listOf(one, two).fold(emptyList<DayTally>()) { all, s -> all.with(s) }.single()
        assertEquals(2, day.ledger.scans)
        assertEquals(1, day.ledger.screensOn)
        assertEquals(1, day.ledger.charging)
        assertEquals(mapOf("wifi" to 2), day.ledger.networks)
    }

    @Test fun parts() {
        assertEquals(listOf(Part("B", 3, 75.0), Part("A", 1, 25.0)), partsOf(mapOf("A" to 1, "B" to 3, "C" to 0)))
        assertEquals("under 1%", percentText(0.4))
        assertEquals("1 in 8", oneIn(5, 40))
        assertNull(oneIn(0, 40))
        assertNull(oneIn(30, 40))
    }
}
