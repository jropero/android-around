package uk.co.ekult.around

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Invented devices only. */
class TalkTest {
    private fun Chatter.say(time: Long, who: String, what: Int = 1) = line("b", time, who, "", -60, what)

    @Test fun `who calls most is first, and repeating is not new`() {
        val chatter = Chatter()
        repeat(10) { chatter.say(10_000L + it * 200, "often") }
        chatter.say(10_500, "rare", 1)
        chatter.say(11_500, "rare", 2)
        chatter.line("w", 11_000L, "a network", -50, 1)
        val talk = chatter.now(12_000) { it }
        assertEquals(listOf("often", "rare"), talk.talkers.map { it.id })
        assertEquals(12, talk.total)
        assertEquals(75, talk.repeated)
        assertEquals(12 / 5.0, talk.perSecond, 0.001)
        assertEquals(200L, talk.talkers[0].beat)
        assertNull(talk.talkers[1].beat)
        assertEquals(2, talk.talkers[1].said)
    }

    @Test fun `old messages leave, and so does who is silent`() {
        val chatter = Chatter()
        chatter.say(1_000, "gone")
        chatter.say(1_000, "here")
        chatter.say(20_000, "here")
        val talk = chatter.now(20_500) { it }
        assertEquals(listOf("here"), talk.talkers.map { it.id })
        assertEquals(listOf(20_000L), talk.talkers.single().times)
        assertEquals(2, talk.talkers.single().total)
    }

    @Test fun `two addresses of one device are one, and an unknown one waits`() {
        val chatter = Chatter()
        chatter.say(1_200, "b")
        chatter.say(1_000, "a")
        chatter.say(1_100, "unknown")
        val talk = chatter.now(1_500) { if (it == "unknown") null else "one" }
        assertEquals(listOf(1_000L, 1_200L), talk.talkers.single().times)
    }

    @Test fun `messages of a recorded moment`() {
        val said = saidIn(sequenceOf("# around", "A\t1\taa\tCHANGING", "b\t500\t1\t9\t-50", "b\t2000\t1\t9\t-50\t1", "b\t1500\t1\t8\t-50", "b\t1600\t7\t8\t-50", "b\tx", "w\t1500\t1\t-60"), 1_000, 2_000)
        assertEquals(listOf(1_500L to "8", 2_000L to "9"), said.map { it.time to it.what })
        assertEquals("aa", said.first().address)
    }

    @Test fun `a rhythm in words`() {
        assertEquals("about 5 times a second", beatText(210))
        assertEquals("about 2 times a second", beatText(456))
        assertEquals("about once a second", beatText(1_020))
        assertEquals("about every 2 s", beatText(2_100))
        assertTrue(Kind.entries.all { it.call.endsWith(".") || it.call.endsWith("?") })
    }
}
