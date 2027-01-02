package uk.co.ekult.around

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** All names here are invented, or the usual ones of a maker with an invented number. */
class NetNamesTest {
    private fun all(kind: NameKind, vararg names: String) = names.forEach { assertEquals(it, kind, nameKindOf(it)) }
    private fun points(vararg names: String) = names.mapIndexed { i, name -> Point(name, "00:11:22:33:44:%02x".format(i), -60, 2437, null, "") }

    @Test fun theOnesOfTheFactory() = all(
        NameKind.FACTORY,
        "FRITZ!Box 1234 AB", "Sunrise_1234567", "UPC12AB34C", "qqq-12345", "qqq-12345 5GHz", "qqq-12345_EXT", "DIRECT-00-HP Laser", "Zyxel_00AA", "My VW 0000", "Car_Wifi_0000",
        "iPhone von Mara", "Mara's iPhone", "S00 Ultra von Mara", "WLAN", "Guest-WiFi", "Home_5G", "12345", "aB3dE5fG7h", "Something 0A1B2C3D", "",
    )

    @Test fun theOnesSomebodyChose() = all(
        NameKind.OWN, "Villa Mara", "mara", "Mara1980", "Mara_5GHz", "ABC1901", "Acme Guest", "HotelAcme", "Weidenweg 7", "MaraHome", "Saltimbocca", "4000 Mara Bar",
    )

    @Test fun perhapsAJoke() = all(
        NameKind.PLAYFUL, "Pretty Fly for a Wi-Fi", "Skynet", "It_hurts_when_IP", "404 not found", "NichtFuerDich", "Go away!", "this one belongs to Mara", "\uD83D\uDC1F Mara",
    )

    @Test fun theNewestFirstAndWithoutTheFactory() {
        val book = NameBook().with(100, points("Villa Mara", "qqq-12345", ""), short = true).with(200, points("Villa Mara", "Kiosk Mara"), short = true)
        assertEquals(listOf("Kiosk Mara", "Villa Mara"), book.chosen.map { it.name })
        assertEquals(listOf(200L, 100L), book.chosen.map { it.called.first })
        assertEquals(2, book.names.getValue("Villa Mara").scans)
        assertEquals(3, book.names.size)
        assertSame(book, book.with(200, points("Late"), short = true))
    }

    @Test fun fromAToZ() {
        val book = NameBook().with(100, points("mara", "#Mia", "Émile", "Zoo", "4000 Mara Bar", "ela", "!?! Mara"), short = true)
        val all = byLetter(book.chosen)
        assertEquals(listOf("E", "M", "Z", "#"), all.map { it.first })
        assertEquals(listOf("ela", "Émile", "!?! Mara", "mara", "#Mia", "Zoo", "4000 Mara Bar"), all.flatMap { it.second }.map { it.name })
    }

    @Test fun byTheCountryTheyAreSetTo() {
        fun set(name: String, code: String?) = Point(name, "00:11:22:33:44:55", -60, 2437, null, "", listOfNotNull(code?.let { 7 to (it + " ").toByteArray() }))
        val book = NameBook().with(100, listOf(set("Villa Mara", "DE"), set("Villa Mara", "NL"), set("Kiosk Mara", "DE"), set("Mara", null), set("Mia", "XA"), set("Ela", "EU")), short = true)
        val all = byCountry(book.chosen)
        assertEquals(listOf("Germany", "European Union", "Netherlands", "no real country (XA)", "does not say"), all.map { it.first })
        assertEquals(listOf("Kiosk Mara", "Villa Mara"), all.first().second.map { it.name })
        assertTrue(NameBook().isOld)
        assertTrue(!book.isOld)
    }

    @Test fun wiFiAndBrandInOneLine() {
        fun tells(maker: String?, wave: Int? = 6) = Point("Villa Mara", "00:11:22:33:44:50", -60, 5180, wave, "", listOfNotNull(maker?.let { 221 to "0050f2041021%04x".format(it.length).unhex() + it.toByteArray() }))
        fun details(point: Point, card: String? = null) = NameBook().with(100, listOf(point), short = true) { card }.names.getValue("Villa Mara").details
        assertEquals("Wi-Fi 6 · Acme", details(tells("Acme Technologies Co., Ltd."), "Other"))
        assertEquals("Wi-Fi 6 · Acme", details(tells("Broadcom"), "Acme"))
        assertEquals("Wi-Fi 6", details(tells("Broadcom"), "MediaTek Inc."))
        assertEquals("", details(tells(null, null)))
    }

    @Test fun brandsAndWhomTheySellTo() {
        fun point(name: String, vararg blocks: String) = Point(name, "02:11:22:33:44:50", -60, 5180, 6, "", blocks.map { 221 to it.unhex() })
        assertEquals("Cisco Meraki", brandOf(listOf(point("a", "00409601", "00180a01"))) { null })
        assertEquals("Cisco", brandOf(listOf(point("a", "00409601"))) { null })
        assertEquals(null, brandOf(listOf(point("a", "0050f201", "8cfdf001"))) { null })
        assertEquals("HPE Aruba", brandOf(listOf(point("a"))) { "Hewlett Packard Enterprise" })
        assertEquals("HP", brandOf(listOf(point("a"))) { "HP" })
        assertEquals("AVM", brandOf(listOf(point("a"))) { "AVM Audiovisuelles Marketing und Computersysteme GmbH" })
        assertEquals(listOf(Market.BUSINESS, Market.HOME, Market.UNCLEAR, Market.UNCLEAR), listOf("Fortinet", "AVM", "Ubiquiti", null).map(::marketOf))
        val book = NameBook().with(100, listOf(point("Villa Mara"), point("Oak Lodge", "00090f01"), point("Birch Lodge", "00090f01")), short = true)
        assertEquals(listOf("Fortinet" to listOf("Birch Lodge", "Oak Lodge"), "does not say" to listOf("Villa Mara")), byBrand(book.chosen).map { (brand, names) -> brand to names.map { it.name } })
    }

    @Test fun whereItWasHeardBest() {
        fun scan(level: Int) = listOf(Point("Villa Mara", "00:11:22:33:44:50", level, 5180, 6, "", levels = listOf(level)))
        fun at(lat: Double) = listOf(Fix(5_000, lat, 7.0, 8f))
        val book = NameBook().with(100, scan(-70), short = true, fixes = at(10.0)).with(200, scan(-50), short = true, fixes = at(10.0005))
            .with(300, scan(-60), short = true, fixes = at(10.1)).with(400, scan(-40), short = true)
        val called = book.names.getValue("Villa Mara")
        assertEquals(400L to -40, called.best to called.level)
        // The first is near the second, which was stronger; the last had no position.
        assertEquals(listOf(200L, 300L), called.spots.map { it.at })
    }

    @Test fun onlyWhereItIsOpen() {
        fun point(name: String, bssid: String, guard: String) = Point(name, bssid, -60, 5180, 6, guard, levels = listOf(-60))
        fun at(lat: Double) = listOf(Fix(5_000, lat, 7.0, 8f))
        val book = NameBook().with(100, listOf(point("Oak Guests", "00:11:22:33:44:50", "[WPA2-PSK]"), point("Villa Mara", "00:11:22:33:55:50", "[WPA2-PSK]")), short = true, fixes = at(10.0))
            .with(200, listOf(point("Oak Guests", "00:11:22:33:66:50", "[ESS]"), point("HP-Print-42-ENVY", "00:11:22:33:77:50", "[ESS]")), short = true, fixes = at(10.1))
        assertEquals(listOf("Oak Guests"), book.open.map { it.name })
        assertEquals(listOf(200L), book.open.single().called.spots.filter { it.open }.map { it.at })
    }

    @Test fun aScanThatStillGrowsIsReadAgain() {
        val growing = NameBook().with(100, points("Villa Mara"), short = false, over = false)
        val done = growing.with(100, points("Villa Mara", "Kiosk Mara"), short = false)
        assertEquals(0, growing.longUpTo)
        assertEquals(100, done.longUpTo)
        assertTrue(done.names.values.all { it.scans == 1 })
    }

    @Test fun anOlderLongScanSetsTheFirstTime() {
        val book = NameBook().with(200, points("Villa Mara"), short = true).with(100, points("Villa Mara"), short = false)
        assertEquals(100, book.names.getValue("Villa Mara").first)
        assertEquals(200, book.names.getValue("Villa Mara").last)
    }
}
