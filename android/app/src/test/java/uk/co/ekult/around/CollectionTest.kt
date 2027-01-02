package uk.co.ekult.around

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** All devices, networks and places here are invented; the way is in the middle of the sea. */
class CollectionTest {
    private val names = Names(mapOf("0426" to "Husqvarna", "044D" to "VEGA Grieshaber"), emptyMap(), mapOf("001122" to "Husqvarna", "001133" to "Traficon", "001144" to "Nuki Home Solutions"))
    private val decoder = Decoder(names)

    private fun heard(address: String, advert: String, name: String? = null, level: Int = -70, levels: List<Int> = emptyList(), kind: AddressKind = AddressKind.PUBLIC) =
        sightOf(Heard(address, kind, name, false, false, level, 0, 0, 1, listOf(Advert(advert.unhex())), emptyList(), 1, levels), decoder, names)
    private fun finds(vararg sights: Sight, points: List<Point> = emptyList(), fixes: List<Fix> = emptyList()) = findsIn(sights.toList(), points, fixes, names).associateBy { it.species.id }
    private fun point(caps: String, bssid: String = "02:00:00:00:00:01", generation: Int? = 6) = Point("Net", bssid, -60, 2437, generation, caps)

    @Test fun theListIsSound() {
        assertEquals(SPECIES.size, SPECIES.map { it.id }.toSet().size)
        assertEquals(SPECIES.size, SPECIES.map { it.name }.toSet().size)
        assertTrue(SPECIES.none { ' ' in it.id })
        assertEquals(emptyList<String>(), SPECIES.filter { pictureOf(it).isEmpty() }.map { it.id })
        // Two that say the same could not be told apart.
        assertEquals(SPECIES.size, SPECIES.map { labelOf(it).run { "$brand $thing" } }.toSet().size)
        assertTrue(Grade.entries.all { grade -> SPECIES.any { it.grade == grade } })
    }

    @Test fun theNumberOfACompanyAloneIsOnlyAHint() {
        val other = "AA:BB:CC:00:00:01"
        assertFalse(finds(heard(other, "04ff2604 01"))["mower"]!!.sure)
        assertTrue(finds(heard("00:11:22:00:00:01", "04ff2604 01"))["mower"]!!.sure)
        assertTrue(finds(heard(other, "04ff2604 01", name = "Automower 1"))["mower"]!!.sure)
        assertTrue(finds(heard(other, "0303 5dfe"))["grundfos"]!!.sure)
        assertFalse(finds(heard(other, "04ff4d04 01"))["vega"]!!.sure)
    }

    @Test fun numbersThatOthersUseTooAreNoHintAlone() {
        val other = "AA:BB:CC:00:00:01"
        assertTrue(finds(heard(other, "04ff9300 01", name = "BRC1H 00"))["daikin"]!!.sure)
        assertNull(finds(heard(other, "04ff9300 01", name = "Lamp"))["daikin"])
        assertTrue(finds(heard(other, "04ff8c01 01", name = "Stratos 1"))["wilo"]!!.sure)
        assertTrue(finds(heard(other, "0303 4dfe"))["casambi"]!!.sure)
        assertTrue(finds(heard(other, "04ff2d01 01", name = "ILCE-0"))["photocamera"]!!.sure)
        assertNull(finds(heard(other, "04ff2d01 01", name = "LE_WH-0"))["photocamera"])
    }

    @Test fun aNameAloneSaysNothing() {
        assertTrue(finds(heard("AA:BB:CC:00:00:01", "020106", name = "Mara's phone")).isEmpty())
        assertTrue(finds(heard("00:11:44:00:00:01", "020106", name = "Nuki_1"))["nuki"]!!.sure)
    }

    @Test fun aMadeUpAddressHasNoMaker() {
        assertTrue(finds(heard("00:11:22:00:00:01", "020106", kind = AddressKind.STATIC)).isEmpty())
    }

    @Test fun theModelWithoutTheNumberOfTheDevice() {
        fun model(id: String, name: String?) = speciesOf(id)!!.modelIn(name)
        assertEquals("Forerunner 265", model("garmin", "Forerunner 265"))
        assertEquals("Polar H10", model("polar", "Polar H10 A1B2C3D4"))
        assertEquals("Automower 430X", model("mower", "Automower 430X"))
        assertNull(model("hager", "HG001ABC"))
        assertNull(model("nuki", "Nuki_1A2B3C4D"))
        assertNull(model("garmin", "Mara's watch 2"))
        assertNull(model("garmin", null))
        assertNull(model("tesla", "S0123456789abcdefC"))
    }

    @Test fun wordsForASearch() {
        assertEquals("AirTag bluetooth", speciesOf("airtag")!!.search)
        assertEquals("Wi-Fi 7", speciesOf("wifi7")!!.search)
    }

    @Test fun networks() {
        assertTrue(finds(points = listOf(point("[WEP][ESS]")))["wep"]!!.sure)
        assertNull(finds(points = listOf(point("[WPA2-PSK-CCMP][ESS]")))["wep"])
        assertFalse(finds(points = listOf(point("[ESS]", "00:11:33:00:00:01")))["traffic"]!!.sure)
        assertNotNull(finds(points = listOf(point("[ESS]", generation = 7)))["wifi7"])
    }

    @Test fun thePlaceIsWhereItWasHeardBest() {
        val fixes = listOf(Fix(5_000, 10.0, -30.0, 5f), Fix(15_000, 10.1, -30.0, 5f), Fix(25_000, 10.2, -30.0, 5f))
        val lamp = heard("AA:BB:CC:00:00:01", "0303 5dfe", levels = listOf(-90, -60, -80))
        assertEquals(Place(10.1, -30.0, 5), finds(lamp, fixes = fixes)["grundfos"]!!.place)
        assertNull(placeOf(listOf(0, 0, 0), fixes))
        assertNull(placeOf(listOf(-60), listOf(Fix(5_000, 10.0, -30.0, 90f))))
        assertNull(placeOf(List(20) { 0 } + -60, fixes))
    }

    private fun haul(at: Long, vararg finds: Pair<String, Boolean>) = Haul(at, LISTEN_MS, 0, 0, 1, 1, 1, finds.map { (id, sure) -> Catch(id, sure, 1) })

    @Test fun theRulesOfAScanAreWritten() {
        val json = Json { ignoreUnknownKeys = true }
        val old = """{"at":1,"length":1,"walked":0,"rode":0,"addresses":1,"points":1,"most":1,"finds":[]}"""
        assertEquals(1, json.decodeFromString<Haul>(old).rules)
        assertTrue("\"rules\":$RULES" in json.encodeToString(haulOf(1, Around())))
    }

    @Test fun firstSeenThenCaught() {
        val album = Album(listOf(haul(3, "wilo" to true, "apple" to true), haul(1, "wilo" to false, "apple" to true), haul(2, "vega" to false)))
        assertEquals(listOf("apple"), album.newIn(1).map { it.id })
        assertEquals(emptyList<String>(), album.newIn(2).map { it.id })
        assertEquals(listOf("wilo"), album.newIn(3).map { it.id })
        assertEquals(listOf("vega"), album.onlySeen.map { it.id })
        assertEquals(listOf(1, 1, 2), album.growth)
        assertEquals(listOf(3L, 1L), album.of(speciesOf("wilo")!!).map { it.at })
    }

    @Test fun whatIsStillOutThere() {
        assertNull(Album(listOf(haul(1, "apple" to true))).outThere)
        val all = (1L..5L).map { haul(it, "apple" to true) }
        assertEquals(1, Album(all).outThere)
        // Two met once, one twice: 4 + 4/5 * 4/2.
        assertEquals(5, Album(all.dropLast(2) + haul(4, "apple" to true, "wilo" to true, "sonos" to true) + haul(5, "apple" to true, "sonos" to true, "tesla" to true)).outThere)
    }

    @Test fun atLeastAndAtMost() {
        fun tag(vararg levels: Int) = heard("AA:BB:CC:00:00:01", "020106", levels = levels.toList())
        assertEquals("at least 2, at most 3", between(listOf(tag(-60, -60, 0), tag(0, -70, 0), tag(0, 0, -70))))
        assertEquals("1", between(listOf(tag(-60))))
        assertEquals("at most 2", between(listOf(tag(), tag())))
    }

    @Test fun walkingAndRiding() {
        fun way(vararg metres: Int) = Route(metres.mapIndexed { i, m -> Fix(i * 60_000L, 10.0 + m / 111_320.0, -30.0, 5f) }).pace
        val pace = way(0, 80, 480, 480)
        assertTrue("$pace", pace.walked in 78..82 && pace.rode in 398..402)
        assertEquals("You walked about 80 m and rode 1.5 km", wayText(Pace(80, 1500, 0)))
        assertEquals("You walked about 80 m", wayText(Pace(80, 0, 0)))
    }
}
