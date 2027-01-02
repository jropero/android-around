package uk.co.ekult.around

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Invented lines only. */
class ContextTest {
    @Test fun aStateLineSaysWhatThePhoneWasDoing() {
        val state = stateOfLine("x\t0\t1\t73\t1\twifi\t1\t1\t0")!!
        assertTrue(state.screen)
        assertEquals(73, state.battery)
        assertTrue(state.charging)
        assertEquals("wifi", state.network)
        assertTrue(state.location)
        assertTrue(state.bluetooth)
        assertFalse(state.wifi)
        assertNull(stateOfLine("x\t0\t1\tno"))
        assertNull(stateOfLine("b\t0\t1\t2\t3\t4\t5\t6\t7"))
    }

    @Test fun anOwnLineSaysWhichNetwork() {
        val own = ownLinkOfLine("o\t12000\tAA:BB:CC:DD:EE:01\tInventedNet\t-55\t5180\t[RSN-PSK][ESS]")!!
        assertEquals("AA:BB:CC:DD:EE:01", own.bssid)
        assertEquals("InventedNet", own.ssid)
        assertEquals(-55, own.level)
        assertEquals("5 GHz", own.band)
        assertNull(ownLinkOfLine("o\t1\tbad"))
    }

    @Test fun aLogAddsUpItsStateAndSensors() {
        val ledger = ledgerOf(sequenceOf(
            "# around 1\tstarted 0",
            "x\t0\t0\t80\t0\tmobile\t1\t0\t1",
            "x\t10000\t1\t79\t0\twifi\t1\t1\t1",
            "o\t5000\tAA:BB:CC:DD:EE:02\tOther\t-60\t2437\t[RSN-PSK][ESS]",
            "a\t100\t0\t0\t9.8", "a\t300\t3\t0\t4.0", "a\t500\t0\t0\t9.7",
            "y\t100\t0\t0\t0.1", "y\t300\t0\t0\t2.5",
            "i\t1000\t12.5", "i\t2000\t40", "i\t3000\tnot-a-number",
        ))
        assertEquals(1, ledger.scans)
        assertEquals(1, ledger.states)
        assertEquals(0, ledger.screensOn)
        assertEquals(0, ledger.charging)
        assertEquals(80, ledger.batterySum)
        assertEquals(mapOf("mobile" to 1), ledger.networks)
        assertEquals(0, ledger.locationOff)
        assertEquals(1, ledger.bluetoothOff)
        assertEquals(0, ledger.wifiOff)
        assertEquals(1, ledger.own)
        assertEquals(mapOf("2.4 GHz" to 1), ledger.ownBands)
        assertEquals(3, ledger.accelSamples)
        assertEquals(1, ledger.movingScans)
        assertEquals(2, ledger.gyroSamples)
        assertEquals(1, ledger.turningScans)
        assertEquals(2, ledger.lightSamples)
        assertEquals(52.5, ledger.lightSum, 0.001)
        assertEquals(40f, ledger.lightMax, 0.001f)
    }

    @Test fun aLedgerSurvivesTheCollectionFile() {
        val day = DayTally("2027-02-03", 1, Tally(), ledger = Ledger(scans = 1, states = 1, screensOn = 1, ownBands = mapOf("5 GHz" to 1)))
        val haul = Haul(1, 600_000, 0, 0, 1, 1, 1, emptyList(), ledger = Ledger(scans = 1, lightSamples = 2, lightSum = 30.0, lightMax = 20f))
        val saving = Saving(0, listOf(haul), listOf(day), 1)
        val back = Json.decodeFromString<Saving>(Json.encodeToString(Saving.serializer(), saving))
        assertEquals(1, back.days.single().ledger.screensOn)
        assertEquals(mapOf("5 GHz" to 1), back.days.single().ledger.ownBands)
        assertEquals(30.0, back.hauls.single().ledger.lightSum, 0.001)
        assertEquals(20f, back.hauls.single().ledger.lightMax, 0.001f)
    }

    @Test fun twoLedgersAddUp() {
        val a = Ledger(scans = 2, states = 2, batterySum = 100, networks = mapOf("wifi" to 2), lightSamples = 1, lightSum = 10.0, lightMax = 10f)
        val b = Ledger(scans = 1, states = 1, batterySum = 60, networks = mapOf("wifi" to 1, "mobile" to 1), lightSamples = 1, lightSum = 20.0, lightMax = 25f)
        val sum = a + b
        assertEquals(3, sum.scans)
        assertEquals(160, sum.batterySum)
        assertEquals(mapOf("wifi" to 3, "mobile" to 1), sum.networks)
        assertEquals(30.0, sum.lightSum, 0.001)
        assertEquals(25f, sum.lightMax, 0.001f)
        assertEquals(160, sum.batterySum)
        assertEquals(15.0, sum.lightSum / sum.lightSamples, 0.001)
    }
}
