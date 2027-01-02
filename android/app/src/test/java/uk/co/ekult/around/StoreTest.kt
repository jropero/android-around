package uk.co.ekult.around

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StoreTest {
    @get:Rule val temporary = TemporaryFolder()
    private val folder get() = temporary.root
    private val walks = listOf(Walk(1, listOf(1, 2), 300, 4, 5))

    @Test
    fun `gives back what was written, and leaves nothing else`() {
        val file = jsonFile<List<Walk>>("walks")
        assertNull(file.read(folder))
        assertTrue(file.write(folder, walks))
        assertEquals(walks, file.read(folder))
        assertEquals(listOf("walks.json"), folder.list()!!.toList())
    }

    @Test
    fun `a precious file that cannot be read is set aside`() {
        File(folder, "walks.json").writeText("[{broken")
        assertNull(jsonFile<List<Walk>>("walks", precious = true).read(folder))
        val name = folder.list()!!.single()
        assertTrue(name.startsWith("walks-") && name.endsWith(".broken"))
        assertEquals("[{broken", File(folder, name).readText())
    }

    @Test
    fun `one that can be made again stays until it is`() {
        File(folder, "walks.json").writeText("[{broken")
        assertNull(jsonFile<List<Walk>>("walks").read(folder))
        assertEquals(listOf("walks.json"), folder.list()!!.toList())
    }

    @Test
    fun `says when it could not be saved`() {
        assertFalse(jsonFile<List<Walk>>("walks").write(File(folder, "missing"), walks))
    }
}
