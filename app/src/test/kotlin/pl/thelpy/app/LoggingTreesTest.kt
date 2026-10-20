package pl.thelpy.app

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import timber.log.Timber

/** T-009 / SPEC §12: a Timber tree is planted in debug only, and only once. */
class LoggingTreesTest {
    @Before
    fun setUp() = Timber.uprootAll()

    @After
    fun tearDown() = Timber.uprootAll()

    @Test
    fun debugPlantsOneTree() {
        plantLoggingTrees(isDebug = true)
        plantLoggingTrees(isDebug = true)
        assertEquals(1, Timber.treeCount)
    }

    @Test
    fun releasePlantsNoTree() {
        plantLoggingTrees(isDebug = false)
        assertEquals(0, Timber.treeCount)
    }
}
