package pl.thelpy.convention.demo

import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import pl.thelpy.convention.watch.WatchSource
import pl.thelpy.convention.watch.applicationIdOverride
import pl.thelpy.convention.watch.watchSourceOf

/** D-103: `-Pthelpy.demo=true` turns only mockRelease into the demo build; without it nothing changes. */
class DemoBuildTest {
    @Test
    fun `unset blank or false property is no demo`() {
        assertFalse(parseDemo(null))
        assertFalse(parseDemo(""))
        assertFalse(parseDemo("false"))
        assertTrue(parseDemo(" TRUE "))
    }

    @Test
    fun `any other value fails the build`() {
        val error = assertThrows<GradleException> { parseDemo("1") }
        assertTrue(error.message.orEmpty().contains(DEMO_PROPERTY))
    }

    @Test
    fun `only mockRelease is the demo build`() {
        assertTrue(demoApplies("mock", "release", demo = true))
        listOf("mock" to "debug", "remote" to "release", "remote" to "debug", "mock" to "releaseCheck").forEach {
            assertFalse(demoApplies(it.first, it.second, demo = true), it.toString())
        }
        assertFalse(demoApplies("mock", "release", demo = false))
    }

    @Test
    fun `the demo build talks to the real watch under the phone package`() {
        assertEquals(WatchSource.REAL, watchSourceOf("mock", "release", realWatch = false, demo = true))
        assertEquals("pl.thelpy.app", applicationIdOverride("mock", "release", false, "pl.thelpy.app", demo = true))
    }

    @Test
    fun `without the property mockRelease keeps the simulator and its own package`() {
        assertEquals(WatchSource.SIMULATED, watchSourceOf("mock", "release", realWatch = false, demo = false))
        assertNull(applicationIdOverride("mock", "release", false, "pl.thelpy.app", demo = false))
    }

    @Test
    fun `screen recording is allowed in every release with the property, never in debug or without it`() {
        assertTrue(screenRecordingApplies("release", demo = true))
        assertFalse(screenRecordingApplies("release", demo = false))
        assertFalse(screenRecordingApplies("debug", demo = true))
        assertFalse(screenRecordingApplies("releaseCheck", demo = true))
    }
}
