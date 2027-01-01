package uk.co.ekult.around

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** All networks here are invented. */
class NetworkTest {
    @Test fun `own network is the box in use and others with its name`() {
        val used = point("00:11:22:33:44:50").copy(inUse = true)
        val repeater = point("00:11:22:99:44:50")
        val other = point("00:11:22:55:44:50", ssid = "Other")
        assertEquals(setOf(used.bssid, repeater.bssid), ownOf(listOf(used, repeater, other)).map { it.id }.toSet())
        assertEquals(0, ownOf(listOf(repeater, other)).size)
        // Two hidden networks are not the same one.
        assertEquals(1, ownOf(listOf(used.copy(ssid = ""), repeater.copy(ssid = ""))).size)
    }

    private fun point(bssid: String, ssid: String = "Home", level: Int = -60, caps: String = "[WPA2-PSK-CCMP-128][ESS]", vararg elements: Pair<Int, String>) =
        Point(ssid, bssid, level, 2437, 6, caps, elements.map { it.first to it.second.unhex() })

    @Test fun protection() {
        assertEquals(Guard.OPEN, guardOf("[ESS]"))
        assertEquals(Guard.OPEN, guardOf("[RSN-OWE_TRANSITION-CCMP-128][ESS]"))
        assertEquals(Guard.OPEN_ENCRYPTED, guardOf("[RSN-OWE-CCMP-128][ESS]"))
        assertEquals(Guard.PASSWORD, guardOf("[WPA2-PSK-CCMP-128][RSN-PSK-CCMP-128][ESS][WPS]"))
        assertEquals(Guard.NEW_PASSWORD, guardOf("[RSN-PSK+SAE-CCMP-128][ESS]"))
        assertEquals(Guard.OLD, guardOf("[WPA-PSK-TKIP][ESS]"))
        assertEquals(Guard.PERSONAL, guardOf("[WPA2-EAP/SHA1-CCMP-128][ESS]"))
    }

    @Test fun whatTheBoxSaysOfItself() {
        val wps = "0050f204" + "104a000110" + "10210004" + "41636d65" + "10230003" + "583130" + "10240001" + "31" + "10110004" + "426f7821"
        val box = boxOf(point("00:11:22:33:44:50", elements = arrayOf(221 to "00101802", 221 to wps)))!!
        assertEquals("Acme X10", box.title)
        assertEquals("Box!", box.name)
        assertNull(box.number)
        assertNull(boxOf(point("00:11:22:33:44:50", elements = arrayOf(221 to "0050f2041021"))))
        assertNull(boxOf(point("00:11:22:33:44:50", elements = arrayOf(221 to "0050f20410210fff41"))))
    }

    @Test fun loadAndCountry() {
        val busy = point("00:11:22:33:44:50", elements = arrayOf(11 to "0e00 80 0000", 7 to "434820"))
        assertEquals(Load(14, 50), loadOf(busy))
        assertEquals("CH", countryOf(busy))
        assertNull(countryOf(point("00:11:22:33:44:50", elements = arrayOf(7 to "0000"))))
    }

    @Test fun trafficLight() {
        assertEquals(
            listOf(Traffic.FREE, Traffic.FREE, Traffic.BUSY, Traffic.BUSY, Traffic.CROWDED, Traffic.CROWDED),
            listOf(0, 29, 30, 60, 61, 100).map { Load(1, it).traffic },
        )
        val load = { hex: String -> arrayOf(11 to hex) }
        val box = Router(listOf(point("00:11:22:33:44:50", elements = load("0100 80 0000")), point("00:11:22:33:44:51", elements = load("0100 40 0000"))))
        // Two networks on the same channel: said once.
        assertEquals(listOf(50), box.channels.map { it.second.busy })
    }

    @Test fun mostUsedFirst() {
        fun box(bssid: String, level: Int, vararg busy: Pair<Int, String>) =
            Router(busy.map { (mhz, hex) -> point(bssid, level = level, elements = arrayOf(11 to "0100 $hex 0000")).copy(frequency = mhz) }.ifEmpty { listOf(point(bssid, level = level)) })
        val silent = box("00:11:22:33:44:50", -30)
        val idle = box("00:11:22:33:45:50", -40, 2437 to "00")
        // Two channels of one band: the busier one. The other band has its own light.
        val both = box("00:11:22:33:46:50", -80, 2437 to "40", 5180 to "20", 5500 to "80")
        val near = box("00:11:22:33:47:50", -50, 2437 to "80")
        assertEquals(listOf("2.4 GHz" to 25, "5 GHz" to 50), both.bands.map { it.first to it.second.busy })
        assertEquals(listOf(near, both, idle, silent), byUse(listOf(silent, idle, both, near)))
    }

    private val wide = arrayOf(61 to "2405", 45 to "000000ffff0000", 192 to "012a00")

    @Test fun widthAndChannel() {
        fun range(mhz: Int, vararg elements: Pair<Int, String>) = rangeOf(point("00:11:22:33:44:50", elements = elements).copy(frequency = mhz))
        assertEquals(2427..2447, range(2437, 61 to "0600"))
        assertEquals(2427..2467, range(2437, 61 to "0605"))
        assertEquals(2407..2447, range(2437, 61 to "0607"))
        assertEquals(5170..5250, range(5180, *wide))
        assertEquals(5170..5330, range(5180, 192 to "012a32"))
        assertEquals(5170..5330, range(5180, 192 to "023200"))
        assertNull(range(5180))
        assertEquals(listOf(1, 6, 13, 14, 36, 149), listOf(2412, 2437, 2472, 2484, 5180, 5745).map { point("").copy(frequency = it).channel })
    }

    @Test fun whoSharesAChannel() {
        fun box(bssid: String, mhz: Int, vararg elements: Pair<Int, String>) = Router(listOf(point(bssid, elements = elements).copy(frequency = mhz)))
        val one = box("00:11:22:33:44:50", 2412, 61 to "0100")
        val all = listOf(one, box("00:11:22:33:45:50", 2422, 61 to "0300"), box("00:11:22:33:46:50", 2432, 61 to "0500"), box("00:11:22:33:47:50", 5180, *wide))
        // Channel 3 overlaps with 1; 5 only touches it.
        assertEquals(1, airsOf(one, all).single().others)
        assertNull(airsOf(one, null).single().others)
    }

    @Test fun speedAndPower() {
        val five = point("00:11:22:33:44:50", elements = arrayOf(*wide, 191 to "00000000faff")).copy(frequency = 5180, generation = 5)
        assertEquals(867, speedOf(five))
        val six = five.copy(generation = 6, elements = five.elements + (EXTENDED + 35 to ("00".repeat(17) + "aaff").unhex()))
        assertEquals(2402, speedOf(six))
        assertNull(speedOf(five.copy(generation = null)))
        assertEquals(listOf(20, null, null), listOf("1400", "0000", "ff00").map { powerOf(point("", elements = arrayOf(35 to it))) })
    }

    @Test fun whatItSaysMore() {
        fun notes(vararg elements: Pair<Int, String>) = notesOf(Router(listOf(point("00:11:22:33:44:50", elements = elements)))).map { it.short }
        val rsn = { group: String, bits: String -> 48 to "0100000fac${group}0100000fac040100000fac02$bits" }
        assertEquals(listOf("can be kicked off"), notes(rsn("04", "0000")))
        assertEquals(listOf("kick-proof if the device can"), notes(rsn("04", "8000")))
        assertEquals(listOf("kick-proof", "old encryption allowed"), notes(rsn("02", "c000")))
        assertEquals(listOf("kick-proof", "WPS"), notes(rsn("04", "c000"), 221 to "0050f204104a000110"))
        assertEquals(listOf("kick-proof", "pairing open now"), notes(rsn("04", "c000"), 221 to "0050f2041041000101"))
        assertEquals(listOf("kick-proof", "suggests better points", "fast handover"), notes(rsn("04", "c000"), 127 to "000008", 54 to "123401"))
        assertEquals(listOf("kick-proof", "called Room 1"), notes(rsn("04", "c000"), 133 to ("00".repeat(10) + "526f6f6d2031" + "00".repeat(14))))
        assertEquals(
            listOf("kick-proof", "knows its neighbours", "lets devices sleep", "slowed by an old device", "tells of 6 GHz", "login by itself (Passpoint)", "says: public and free, a shop"),
            notes(rsn("04", "c000"), 70 to "0200000000", EXTENDED + 35 to "04", 42 to "02", 201 to "00015124ff" + "00028301ffff", 221 to "506f9a1000", 107 to "130601"),
        )
        // Neighbours on 5 GHz only, and a purpose that was left empty.
        assertEquals(listOf("kick-proof"), notes(rsn("04", "c000"), 201 to "00015124ff", 107 to "10"))
        assertEquals(emptyList<String>(), notes())
        // Cut short: nothing is made up, and nothing breaks.
        assertEquals(listOf("can be kicked off"), notes(48 to "0100000fac040900000fac04"))
    }

    @Test fun factsInShort() {
        val box = Router(listOf(point("00:11:22:33:44:50", elements = arrayOf(11 to "0e00 80 0000", 7 to "434820")), point("00:11:22:33:44:51", "")))
        assertEquals(listOf("14 connected", "Wi-Fi 6", "Switzerland", "-60 dBm", "1 hidden"), factsOf(box))
    }

    @Test fun linkedBandsAreOneBox() {
        val link = arrayOf(EXTENDED + 107 to "000009021122334455")
        val routers = routersOf(listOf(
            point("00:11:22:33:44:50", elements = link), point("00:99:88:77:66:50", elements = link), point("00:55:55:55:55:50"),
        ))
        assertEquals(listOf(1, 2), routers.map { it.points.size }.sorted())
    }

    @Test fun oneBoxWithSeveralNetworks() {
        val routers = routersOf(
            listOf(
                point("00:11:22:33:44:50", "Home", -50), point("02:11:22:33:44:51", "Guests", -52, "[ESS]"), point("00:11:22:33:44:5f", "", -60),
                point("00:11:22:33:44:90", "Neighbour", -40), point("00:11:22:33:55:50", "Other", -80),
            ),
        )
        assertEquals(3, routers.size)
        assertEquals(listOf("Neighbour"), routers[0].names)
        assertEquals(listOf("Home", "Guests"), routers[1].names)
        assertEquals(1, routers[1].hidden)
        assertEquals(Guard.OPEN, routers[1].guard)
    }
}
