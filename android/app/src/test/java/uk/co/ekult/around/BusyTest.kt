package uk.co.ekult.around

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BusyTest {
    private fun sight(id: Int, vararg steps: Int) = sightOf(
        Heard("C0:00:00:00:00:%02X".format(id), AddressKind.STATIC, null, false, true, -80, 0, 0, 1, emptyList(), emptyList(), levels = List(STEPS) { if (it in steps) -80 else 0 }),
        Decoder(Names.NONE), Names.NONE,
    )
    private fun scan(vararg sights: Sight) = Around(at = LISTEN_MS, sights = sights.toList(), recorded = true)

    @Test
    fun `the fullest moment is what its radar shows`() {
        val around = scan(sight(1, 5), sight(2, 20), sight(3, 21), sight(4, 22), sight(5, 40, 41))
        val crowd = crowdOf(around, listOf(Fix(Route.middle(22), 1.0, 2.0, 5f), Fix(Route.middle(40), 3.0, 4.0, 5f)))
        assertEquals(22, crowd.step)
        assertEquals(3, crowd.devices)
        assertEquals(around.at(crowd.step).sights.size, crowd.devices)
        assertEquals(crowd.devices, crowd.kinds.sum())
        assertEquals(1.0, crowd.place!!.lat, 0.0)
    }

    @Test
    fun `a scan that only knows minutes is not ranked`() {
        val old = sightOf(Heard("C0:00:00:00:00:01", AddressKind.STATIC, null, false, true, -80, 0, 0, 1, emptyList(), emptyList(), minutes = 3), Decoder(Names.NONE), Names.NONE)
        assertEquals(0, crowdOf(scan(old), emptyList()).devices)
    }

    @Test
    fun `the ranking has the fullest first, and older collections can be read`() {
        fun haul(at: Long, crowd: Crowd?) = Haul(at, LISTEN_MS, 0, 0, 1, 1, 1, emptyList(), crowd = crowd)
        val album = Album(listOf(haul(1, Crowd(3, 10)), haul(2, Crowd(0, 0)), haul(3, Crowd(4, 30)), haul(4, null)))
        assertEquals(listOf(3L, 1L), album.busiest.map { it.at })
        val json = Json { ignoreUnknownKeys = true }
        assertNull(json.decodeFromString<Haul>("""{"at":1,"length":2,"walked":0,"rode":0,"addresses":1,"points":1,"most":1,"finds":[]}""").crowd)
        assertEquals(30, json.decodeFromString<Haul>(json.encodeToString(haul(3, Crowd(4, 30)))).crowd!!.devices)
    }
}
