package uk.co.ekult.around

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** All networks here are invented. */
class NetworkTest {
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
