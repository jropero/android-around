package uk.co.ekult.around

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** All adverts here are invented. */
class DecoderTest {
    private val names = Names(mapOf("004C" to "Apple", "0075" to "Samsung", "0000" to "Ericsson", "0003" to "IBM"), mapOf("FE61" to "Logitech"), mapOf("001122" to "Acme"))
    private val decoder = Decoder(names)

    /** One block: its length is added. */
    private fun block(type: String, data: String) = "%02x".format(data.unhex().size + 1) + type + data
    private fun explain(vararg blocks: String) = decoder.explain(listOf(Advert(blocks.joinToString("").unhex())))
    private fun apple(data: String) = explain(block("01", "1a"), block("ff", "4c00$data"))

    @Test fun readsBlocksNameAndServices() {
        val advert = Advert((block("01", "06") + block("09", "48656c6c6f") + block("03", "0f18 61fe") + block("16", "aafe 10")).unhex())
        assertEquals("Hello", advert.name)
        assertEquals(setOf(0x180F, 0xFE61, 0xFEAA), advert.services)
        assertEquals("10", advert.dataOf(0xFEAA)!!.hex())
    }

    @Test fun surviveWhatIsCutOrEmpty() {
        assertTrue(Advert(ByteArray(0)).blocks.isEmpty())
        assertTrue(Advert("1fff4c00".unhex()).blocks.isEmpty())
        assertEquals(1, Advert("0201060000000000".unhex()).blocks.size)
        for (n in 0..30) decoder.explain(listOf(Advert((block("ff", "4c001219").dropLast(2) + "12".repeat(n)).unhex())))
        listOf("", "02", "0215", "0719", "09", "12", "1219", "1202").forEach { assertEquals("Apple", apple(it).maker) }
        listOf("fcb2", "feaa", "fd5a", "fe2c", "fffa").forEach { explain(block("16", it.chunked(2).reversed().joinToString(""))) }
    }

    @Test fun aFinderNearItsOwnerIsNotLost() {
        val near = apple("12020003")
        assertEquals(Kind.FINDABLE, near.kind)
        assertTrue(near.changesAnyway)
        assertFalse(near.airTag)
        val tag = apple("12021003")
        assertTrue(tag.airTag)
        assertEquals(Kind.FINDABLE, tag.kind)
    }

    @Test fun anAirTagAwayFromItsOwner() {
        val tag = apple("1219" + "90" + "ab".repeat(24))
        assertEquals(Kind.LOST, tag.kind)
        assertEquals("AirTag away from its owner", tag.title)
        assertTrue(tag.airTag)
        assertTrue(tag.facts.any { "low" in it.text })
        assertEquals("Apple device away from its owner", apple("1219" + "00" + "ab".repeat(24)).title)
    }

    @Test fun theAgreedFormatSaysWhetherTheOwnerIsNear() {
        assertEquals(Kind.FINDABLE, explain(block("16", "b2fc 01 01")).kind)
        assertEquals(Kind.LOST, explain(block("16", "b2fc 02 00")).kind)
        assertEquals(Kind.LOST, explain(block("16", "aafe 41 0102")).kind)
        assertEquals(Kind.FINDABLE, explain(block("16", "aafe 40 0102")).kind)
    }

    @Test fun beacons() {
        val beacon = apple("0215" + "11".repeat(16) + "0001" + "0002" + "c5")
        assertEquals(Kind.BEACON, beacon.kind)
        assertTrue(beacon.facts.first().private)
        assertTrue("group 1, place 2" in beacon.facts.first().text)
        assertEquals(Kind.BEACON, explain(block("16", "aafe 10 00")).kind)
    }

    @Test fun aFormatOfAppleIsNotMadeByApple() {
        assertNull(apple("0215" + "11".repeat(16) + "0001" + "0002" + "c5").maker)
        assertNull(apple("0302aabb").maker)
        assertNull(apple("0602aabb").maker)
        assertNull(apple("12022003").maker)
        assertNull(apple("1219" + "20" + "ab".repeat(24)).maker)
        val shared = Decoder(Names(emptyMap(), mapOf("FCB2" to "Apple"), emptyMap()))
        assertNull(shared.explain(listOf(Advert(block("16", "b2fc 02 01").unhex()))).maker)
        // What it says besides tells.
        assertEquals("Samsung", explain(block("ff", "4c00 0215" + "11".repeat(16) + "0001" + "0002" + "c5"), block("ff", "7500 42")).maker)
        assertEquals("Apple", apple("1219" + "00" + "ab".repeat(24)).maker)
    }

    @Test fun findMyNearItsOwnerIsOftenASecondAddress() {
        assertTrue(apple("12020003").second)
        assertFalse(apple("12021003").second)
        assertFalse(apple("1002cc00" + "12020003").second)
    }

    @Test fun aBeaconWithAChangingNumberCannotBeRecognised() {
        val advert = block("16", "aafe 30 00 0102030405060708")
        assertEquals(Kind.BEACON, explain(advert).kind)
        assertFalse(sightOf(heard("C0:00:00:00:00:02", AddressKind.STATIC, null, advert), decoder, names).recognisable)
        assertTrue(sightOf(heard("C0:00:00:00:00:02", AddressKind.STATIC, null, block("16", "aafe 10 00")), decoder, names).recognisable)
    }

    @Test fun logitechIsNotIbm() {
        assertEquals("Logitech", explain(block("03", "61fe"), block("ff", "0300 0102")).maker)
        assertEquals("Logitech", explain(block("03", "61fe"), block("ff", "0300 0102")).title)
        assertEquals("IBM", explain(block("ff", "0300 0102")).maker)
    }

    @Test fun airPlayShowsOnlyAddressesFromInside() {
        val inside = apple("0906 0307 c0a80102")
        assertEquals(Kind.SCREEN, inside.kind)
        assertTrue(inside.facts.any { "192.168.1.2" in it.text && it.private })
        assertFalse(apple("0906 0307 08080808").facts.any { "8.8.8.8" in it.text })
    }

    @Test fun severalPartsInOneAdvert() {
        val both = apple("0c02aabb" + "1002cc00")
        assertEquals(Kind.APPLE, both.kind)
        assertEquals(3, both.facts.size)
        assertTrue(both.facts.any { "code is 12" in it.text })
    }

    @Test fun headphonesWinOverTheRest() {
        assertEquals("AirPods Pro", apple("0703010e20").title)
        val sent = listOf(Advert(block("ff", "4c001002cc00").unhex()), Advert(block("19", "4109").unhex()))
        assertEquals(Kind.AUDIO, decoder.explain(sent).kind)
    }

    @Test fun windowsAndDrones() {
        assertEquals("Windows computer", explain(block("ff", "0600 0109 2002")).title)
        assertNull(explain(block("ff", "0600 0520")).facts.firstOrNull())
        assertEquals(Kind.DRONE, explain(block("16", "faff 0d 01")).kind)
        assertEquals(Kind.SILENT, explain(block("16", "faff 01 01")).kind)
    }

    @Test fun mesh() {
        assertEquals("Part of a Bluetooth Mesh", explain(block("2a", "68aabbcc")).title)
        assertEquals(Kind.HOME, explain(block("2b", "0100")).kind)
    }

    @Test fun onlyTheMaker() {
        assertEquals("Samsung", explain(block("ff", "7500 4204")).title)
        assertEquals("Logitech", explain(block("03", "61fe")).title)
        // Zero is what a careless maker leaves there, not Ericsson.
        assertEquals(Kind.SILENT, explain(block("ff", "0000 01")).kind)
    }

    @Test fun addresses() {
        assertEquals(AddressKind.PUBLIC, AddressKind.of("00:11:22:33:44:55", false))
        assertEquals(AddressKind.STATIC, AddressKind.of("C0:11:22:33:44:55", true))
        assertEquals(AddressKind.CHANGING, AddressKind.of("7F:11:22:33:44:55", true))
        assertEquals(AddressKind.THROWAWAY, AddressKind.of("3F:11:22:33:44:55", true))
        assertEquals("Acme", names.card("00:11:22:33:44:55"))
        assertNull(names.card("02:11:22:33:44:55"))
    }

    private fun heard(address: String, kind: AddressKind, name: String?, vararg blocks: String) =
        Heard(address, kind, name, false, true, -60, 0, 0, 1, listOf(Advert(blocks.joinToString("").unhex())), emptyList())

    @Test fun whoCanBeRecognised() {
        fun sight(heard: Heard) = sightOf(heard, decoder, names)
        assertTrue(sight(heard("C0:11:22:33:44:55", AddressKind.STATIC, null, block("ff", "7500 42"))).recognisable)
        assertFalse(sight(heard("C0:11:22:33:44:55", AddressKind.STATIC, null, block("ff", "4c00 12020003"))).recognisable)
        assertFalse(sight(heard("5F:11:22:33:44:55", AddressKind.CHANGING, null, block("ff", "4c00 1002cc00"))).recognisable)
        assertTrue(sight(heard("5F:11:22:33:44:55", AddressKind.CHANGING, "Tom's watch")).recognisable)
        assertEquals("Acme", sight(heard("00:11:22:33:44:55", AddressKind.PUBLIC, null)).title)
    }

    @Test fun theDisguiseHidesWhatTells() {
        val real = sightOf(heard("00:11:22:33:44:55", AddressKind.PUBLIC, "Tom's TV", block("ff", "4c00 0906 0307 c0a80102")), decoder, names)
        val shown = Disguise().of(real)
        assertEquals("Device 1", shown.title)
        assertNull(shown.address)
        assertNull(shown.adverts)
        assertNotNull(real.adverts)
        assertFalse(shown.meaning.facts.any { "192" in it.text })
    }
}
