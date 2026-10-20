package pl.thelpy.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Runs in every variant; asserts the BASE_URL wiring of SPEC §2.2 for the variant under test. */
class BuildConfigTest {
    @Test
    fun baseUrlDiffersPerFlavor() {
        when (BuildConfig.FLAVOR) {
            "mock" -> assertEquals(MOCK_BASE_URL, BuildConfig.BASE_URL)
            "remote" -> assertNotEquals(MOCK_BASE_URL, BuildConfig.BASE_URL)
            else -> error("Unknown flavor ${BuildConfig.FLAVOR}")
        }
    }

    @Test
    fun debugBaseUrlIsUsableByRetrofit() {
        // remoteRelease without thelpy.baseUrl is rejected by validateRemoteReleaseBaseUrl instead.
        if (BuildConfig.DEBUG) {
            assertTrue(BuildConfig.BASE_URL.isNotBlank())
            assertTrue(BuildConfig.BASE_URL.endsWith("/"))
        }
    }

    private companion object {
        const val MOCK_BASE_URL = "https://mock.thelpy.local/"
    }
}
