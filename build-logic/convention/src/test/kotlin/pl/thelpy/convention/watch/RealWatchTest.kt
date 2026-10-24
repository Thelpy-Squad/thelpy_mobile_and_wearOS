package pl.thelpy.convention.watch

import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class RealWatchTest {
    private val buildTypes = listOf("debug", "release", "releaseCheck")
    private val flavors = listOf("mock", "remote")

    @Test
    fun `unset blank or false property keeps the simulated watch`() {
        assertFalse(parseRealWatch(null))
        assertFalse(parseRealWatch(""))
        assertFalse(parseRealWatch("  "))
        assertFalse(parseRealWatch("false"))
        assertFalse(parseRealWatch("FALSE"))
    }

    @Test
    fun `true turns the switch on`() {
        assertTrue(parseRealWatch("true"))
        assertTrue(parseRealWatch(" True "))
    }

    @Test
    fun `any other value fails the build instead of silently building the simulator`() {
        val error = assertThrows<GradleException> { parseRealWatch("yes") }
        assertTrue(error.message.orEmpty().contains("thelpy.realWatch"))
    }

    @Test
    fun `without the property every mock variant is simulated and remote is always the real watch`() {
        buildTypes.forEach { buildType ->
            assertEquals(WatchSource.SIMULATED, watchSourceOf("mock", buildType, realWatch = false))
            assertEquals(WatchSource.REAL, watchSourceOf("remote", buildType, realWatch = false))
            flavors.forEach { assertFalse(realWatchSwitchApplies(it, buildType, realWatch = false)) }
        }
    }

    @Test
    fun `with the property only mockDebug switches to the real watch`() {
        assertEquals(WatchSource.REAL, watchSourceOf("mock", "debug", realWatch = true))
        assertTrue(realWatchSwitchApplies("mock", "debug", realWatch = true))

        assertEquals(WatchSource.SIMULATED, watchSourceOf("mock", "release", realWatch = true))
        assertEquals(WatchSource.SIMULATED, watchSourceOf("mock", "releaseCheck", realWatch = true))
        buildTypes.forEach { buildType ->
            assertEquals(WatchSource.REAL, watchSourceOf("remote", buildType, realWatch = true))
            assertFalse(realWatchSwitchApplies("remote", buildType, realWatch = true))
        }
        assertFalse(realWatchSwitchApplies("mock", "release", realWatch = true))
        assertFalse(realWatchSwitchApplies("mock", "releaseCheck", realWatch = true))
        assertFalse(realWatchSwitchApplies(null, null, realWatch = true))
    }

    @Test
    fun `only mockDebug with the property drops the mock applicationId suffix`() {
        assertEquals("pl.thelpy.app", applicationIdOverride("mock", "debug", realWatch = true, "pl.thelpy.app"))

        assertNull(applicationIdOverride("mock", "debug", realWatch = false, "pl.thelpy.app"))
        assertNull(applicationIdOverride("mock", "release", realWatch = true, "pl.thelpy.app"))
        buildTypes.forEach { buildType ->
            assertNull(applicationIdOverride("remote", buildType, realWatch = true, "pl.thelpy.app"))
        }
    }

    @Test
    fun `watch sources live in their own directories`() {
        assertEquals("mockSimWatch", WatchSource.SIMULATED.sourceDir)
        assertEquals("realWatch", WatchSource.REAL.sourceDir)
        // A mock-prefixed directory counts as mock code in the remote release R8 check (ReleaseBuild).
        assertTrue(WatchSource.SIMULATED.sourceDir.startsWith(MOCK_FLAVOR))
        assertFalse(WatchSource.REAL.sourceDir.startsWith(MOCK_FLAVOR))
    }
}
