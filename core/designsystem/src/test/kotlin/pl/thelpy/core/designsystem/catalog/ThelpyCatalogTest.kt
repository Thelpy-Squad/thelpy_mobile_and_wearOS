package pl.thelpy.core.designsystem.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** T-017: the catalog lists every runtime component of SPEC §4 exactly once, plus the tokens sheet. */
class ThelpyCatalogTest {
    private val entries = ThelpyCatalog.entries

    @Test
    fun coversEverySpecComponentOnce() {
        // C16 is not a runtime component (notifications, §11); C25/C26 are out of scope.
        val expected = (1..24).filter { it != 16 }.map { "C%02d".format(it) }
        val specIds = entries.mapNotNull { it.specId }
        assertEquals(expected.sorted(), specIds.sorted())
    }

    @Test
    fun idsAndNamesAreUnique() {
        assertEquals(entries.size, entries.map { it.id }.toSet().size)
        assertEquals(entries.size, entries.map { it.name }.toSet().size)
    }

    @Test
    fun everySectionHasEntries_andTokensComeFirst() {
        CatalogSection.entries.forEach { section ->
            assertTrue("$section is empty", entries.any { it.section == section })
        }
        assertEquals("tokens", entries.first().id)
        assertNull(entries.first().specId)
    }

    @Test
    fun entryLookupById() {
        assertNotNull(ThelpyCatalog.entry("thelpy_button"))
        assertNull(ThelpyCatalog.entry("missing"))
    }
}
