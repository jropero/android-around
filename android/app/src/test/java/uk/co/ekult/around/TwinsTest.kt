package uk.co.ekult.around

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** All adverts and addresses here are invented. */
class TwinsTest {
    private val fixed = "00:11:22:33:44:55"
    private val other = "00:11:22:33:44:66"
    private fun one(address: String, kind: AddressKind, level: Int, data: String, levels: List<Int> = emptyList(), history: List<Int?> = emptyList()) =
        Heard(address, kind, null, false, true, level, 10, 20, 2, listOf(Advert(("%02x".format(data.length / 2 + 3) + "ff4c00" + data).unhex())), history, 1, levels)
    private fun stays(level: Int, address: String = fixed) = one(address, AddressKind.PUBLIC, level, "1002cc00", listOf(level, 0), listOf(-70))
    private fun changes(level: Int, address: String = "5F:00:00:00:00:01", last: String = "02") =
        one(address, AddressKind.CHANGING, level, "09060307c0a801$last", listOf(0, level), listOf(-60, null))
    private fun learned(vararg heard: Heard, scans: Int = 10) = (1L..scans).fold(Twins()) { all, at -> all.with(at, heard.toList()) }

    @Test fun learnsWhoBelongsTogether() {
        val heard = listOf(stays(-60), stays(-64, other), changes(-61))
        assertEquals(mapOf("5F:00:00:00:00:01" to fixed), learned(*heard.toTypedArray()).inScan(heard))
        assertTrue(learned(*heard.toTypedArray(), scans = 9).inScan(heard).isEmpty())
    }

    @Test fun twoSideBySideCannotBeToldApart() {
        val heard = arrayOf(stays(-60), stays(-61, other), changes(-60))
        assertTrue(learned(*heard).inScan(heard.toList()).isEmpty())
    }

    @Test fun notWhenItDoesNotFitNow() {
        val twins = learned(stays(-60), changes(-60))
        assertTrue(twins.inScan(listOf(stays(-60), changes(-80))).isEmpty())
        assertTrue(twins.inScan(listOf(stays(-60, other), changes(-60))).isEmpty())
        assertTrue(twins.inScan(listOf(stays(-60), changes(-60, last = "03"))).isEmpty())
    }

    @Test fun aScanCountsOnce() {
        val twins = Twins().with(5, listOf(stays(-60), changes(-60)))
        assertEquals(twins.pairs, twins.with(5, listOf(stays(-60), changes(-60))).pairs)
    }

    @Test fun joinedHasWhatBothSaid() {
        val one = listOf(stays(-60), changes(-58), stays(-90, other)).joined(mapOf("5F:00:00:00:00:01" to fixed))
        assertEquals(listOf(fixed, other), one.map { it.address })
        assertEquals(-58, one[0].level)
        assertEquals(4, one[0].times)
        assertEquals(listOf(-60, -58), one[0].levels)
        assertEquals(listOf(-60, -70), one[0].history)
        val sight = sightOf(one[0], Decoder(Names.NONE), Names.NONE)
        assertEquals(Kind.SCREEN, sight.meaning.kind)
        assertTrue(sight.recognisable)
        assertTrue(sight.meaning.facts.any { "second address" in it.text })
    }

    @Test fun theFilmKnowsThemAsOne() {
        val raw = Raw(mapOf("a" to floatArrayOf(-60f, Float.NaN), "b" to floatArrayOf(Float.NaN, -50f)), emptyList()).joined(mapOf("b" to "a"))
        assertEquals(listOf(-60f, -50f), raw.levels.getValue("a").toList())
        assertEquals(1, raw.levels.size)
    }
}
