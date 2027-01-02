package uk.co.ekult.around

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class PagesTest {
    @Test
    fun `tells which scan the pages behind it are about`() {
        assertEquals(12L, Pages.scanOf(Pages.SCAN + 12))
        assertEquals(12L, Pages.scanOf(Pages.VIA + 12))
        assertNull(Pages.scanOf(Pages.STEP + "12 3"))
        assertNull(Pages.scanOf(Pages.WALK + 12))
        assertEquals(12L to 3, Pages.stepOf(Pages.STEP + "12 3"))
        assertNull(Pages.stepOf(Pages.VIA + 12))
        assertEquals(listOf(1L, 2L), Pages.lastOf(Pages.LAST + "1,2"))
        assertNull(Pages.lastOf(Pages.LAST))
    }

    @Test
    fun `the way back leaves out what is not a page`() {
        val path = listOf(Pages.HOME, Pages.BUSY, Pages.VIA + 12, Pages.STEP + "12 3", Pages.RADAR)
        assertEquals(listOf(Pages.HOME, Pages.BUSY), Pages.back(path))
        assertFalse(Pages.isPage(path[3]))
    }

    @Test
    fun `the same pages about another scan`() {
        assertEquals(listOf(Pages.HOME, Pages.SCAN + 7, Pages.FILM), Pages.about(listOf(Pages.HOME, Pages.SCAN + 12, Pages.FILM), 7))
        assertEquals(listOf(Pages.NEW, Pages.VIA + 7, Pages.REPORT), Pages.about(listOf(Pages.NEW, Pages.VIA + 12, Pages.REPORT), 7))
    }

    @Test
    fun `every page has a title`() {
        assertEquals("now", Pages.titleOf(Pages.HOME))
        assertEquals(Kind.LOST.label, Pages.titleOf(Pages.KIND + Kind.LOST.name))
        assertEquals(Group.AWAY.label, Pages.titleOf(Pages.GROUP + Group.AWAY.name))
        assertEquals(SPECIES.first().name, Pages.titleOf(Pages.SPECIES + SPECIES.first().id))
        assertEquals("the scan", Pages.titleOf(Pages.SCAN + 12))
        assertEquals("medals", Pages.titleOf(Pages.MEDALS))
    }
}
