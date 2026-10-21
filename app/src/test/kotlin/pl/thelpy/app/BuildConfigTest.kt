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

    @Test
    fun releaseBaseUrlIsHttps() {
        // T-083: remoteRelease is validated by validateRemoteReleaseBaseUrl; the check-only variant uses a reserved host.
        if (BuildConfig.BUILD_TYPE == RELEASE_CHECK) assertEquals(RELEASE_CHECK_BASE_URL, BuildConfig.BASE_URL)
        if (!BuildConfig.DEBUG && BuildConfig.FLAVOR == "remote") {
            assertTrue(BuildConfig.BASE_URL, BuildConfig.BASE_URL.startsWith("https://"))
        }
    }

    @Test
    fun versionFollowsTheReleaseScheme() {
        // T-083: versionName x.y.z; versionCode derived from it or set by CI, always positive.
        assertTrue(BuildConfig.VERSION_NAME, Regex("""\d+\.\d+\.\d+""").matches(BuildConfig.VERSION_NAME))
        assertTrue(BuildConfig.VERSION_CODE > 0)
    }

    private companion object {
        const val MOCK_BASE_URL = "https://mock.thelpy.local/"
        const val RELEASE_CHECK = "releaseCheck"
        const val RELEASE_CHECK_BASE_URL = "https://example.invalid/"
    }
}
