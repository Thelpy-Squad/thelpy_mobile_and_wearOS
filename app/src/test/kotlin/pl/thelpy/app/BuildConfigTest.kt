package pl.thelpy.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test
    fun realWatchSwitchIsOffUnlessRequestedAndOnlyInMockDebug() {
        // D-082: the Gradle build passes the parsed -Pthelpy.realWatch to unit tests; the gate runs without it, so this
        // asserts REAL_WATCH == false in every variant the gate tests (mockDebug, remoteDebug, remoteReleaseCheck).
        val requested = System.getProperty("thelpy.realWatch") == "true"
        val mockDebug = BuildConfig.FLAVOR == "mock" && BuildConfig.BUILD_TYPE == "debug"
        assertEquals(requested && mockDebug, BuildConfig.REAL_WATCH)
        if (!mockDebug) assertFalse(BuildConfig.REAL_WATCH)
    }

    @Test
    fun mockApplicationIdHasTheMockSuffixUnlessTheRealWatchIsOn() {
        // The Data Layer pairs only apps with the same package: the real watch needs the watch app's pl.thelpy.app.
        when {
            BuildConfig.REAL_WATCH -> assertEquals(PHONE_APPLICATION_ID, BuildConfig.APPLICATION_ID)
            BuildConfig.FLAVOR == "mock" -> assertEquals("$PHONE_APPLICATION_ID.mock", BuildConfig.APPLICATION_ID)
            else -> assertEquals(PHONE_APPLICATION_ID, BuildConfig.APPLICATION_ID)
        }
    }

    private companion object {
        const val PHONE_APPLICATION_ID = "pl.thelpy.app"
        const val MOCK_BASE_URL = "https://mock.thelpy.local/"
        const val RELEASE_CHECK = "releaseCheck"
        const val RELEASE_CHECK_BASE_URL = "https://example.invalid/"
    }
}
