package pl.thelpy.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * T-075 / CLAUDE.md "No analytics, crash reporting or tracking SDKs" and "No Google Play Services dependencies" (except
 * `play-services-wearable` with its transitive `-base`, `-basement`, `-tasks`) and "No AI/ML in the app": checks the
 * resolved runtime dependencies of the variant under test. `app/build.gradle.kts` writes them (`group:module:version`,
 * one per line) and passes the file as `thelpy.runtimeModules`. Plain JUnit, so it also runs for release: in the gate on
 * `remoteReleaseCheck` through `:app:checkReleaseBuild` (T-083), by hand e.g.
 * `./gradlew :app:testRemoteReleaseUnitTest --tests '*ForbiddenDependenciesTest*' -Pthelpy.baseUrl=https://example.invalid/`.
 */
class ForbiddenDependenciesTest {
    private val modules: List<Module> by lazy {
        val path = System.getProperty(MODULES_PROPERTY)
        require(!path.isNullOrBlank()) { "$MODULES_PROPERTY is not set (see app/build.gradle.kts)" }
        File(path)
            .readLines()
            .filter { it.isNotBlank() }
            .map { line ->
                val (group, name) = line.split(':')
                Module(group, name)
            }
    }

    @Test
    fun theScanSeesTheResolvedTree() {
        // The watch link (:core:sensors) is on every variant's runtime classpath; without it the list is not the tree.
        assertTrue(modules.toString(), Module(GMS, "play-services-wearable") in modules)
        assertTrue(modules.toString(), modules.any { it.group == "com.squareup.okhttp3" })
    }

    @Test
    fun onlyTheWearableDataLayerComesFromPlayServices() {
        assertEquals(emptyList<Module>(), modules.filter { it.isForbiddenPlayServices() })
    }

    @Test
    fun noAnalyticsCrashReportingTrackingOrMlSdks() {
        assertEquals(emptyList<Module>(), modules.filter { it.isForbiddenVendor() })
    }

    @Test
    fun theRulesCatchForbiddenSdks() {
        val samples =
            listOf(
                Module("com.google.firebase", "firebase-analytics"),
                Module("com.google.firebase", "firebase-crashlytics"),
                Module(GMS, "play-services-location"),
                Module(GMS, "play-services-measurement"),
                Module("io.sentry", "sentry-android"),
                Module("com.google.mlkit", "barcode-scanning"),
                Module("com.google.android.play", "integrity"),
            )
        assertTrue(samples.all { it.isForbiddenPlayServices() || it.isForbiddenVendor() })
        assertTrue(
            listOf(Module(GMS, "play-services-wearable"), Module("com.google.zxing", "core")).none {
                it.isForbiddenPlayServices() || it.isForbiddenVendor()
            },
        )
    }

    private fun Module.isForbiddenPlayServices(): Boolean = group == GMS && name !in ALLOWED_GMS

    private fun Module.isForbiddenVendor(): Boolean =
        FORBIDDEN_GROUPS.any { prefix -> group == prefix || group.startsWith("$prefix.") }

    private data class Module(
        val group: String,
        val name: String,
    ) {
        override fun toString(): String = "$group:$name"
    }

    private companion object {
        const val MODULES_PROPERTY = "thelpy.runtimeModules"
        const val GMS = "com.google.android.gms"

        /** CLAUDE.md: the Wearable Data Layer and what it brings transitively, nothing else from Play Services. */
        val ALLOWED_GMS =
            setOf("play-services-wearable", "play-services-base", "play-services-basement", "play-services-tasks")

        /** Group ids (and their sub-groups) of SDKs that report, track or run ML; a match is a hard-rule violation. */
        val FORBIDDEN_GROUPS =
            listOf(
                // Firebase (Analytics, Crashlytics, Messaging, …) and its transport.
                "com.google.firebase",
                "com.google.android.datatransport",
                "com.crashlytics.sdk.android",
                "io.fabric.sdk.android",
                // Google Play libraries outside Play Services (Play Core, Integrity, Review, …), Google Analytics.
                // (Analytics, Ads and every other `com.google.android.gms` artifact fail the Play Services test.)
                "com.google.android.play",
                "com.google.analytics",
                // Crash reporting / monitoring.
                "io.sentry",
                "com.bugsnag",
                "com.instabug.library",
                "com.newrelic.agent.android",
                "com.datadoghq",
                "com.microsoft.appcenter",
                "ch.acra",
                "com.embrace",
                "io.embrace",
                // Product analytics, attribution, push and ads.
                "com.amplitude",
                "com.mixpanel.android",
                "com.segment.analytics.android",
                "com.appsflyer",
                "com.adjust.sdk",
                "com.flurry.android",
                "io.branch.sdk.android",
                "com.onesignal",
                "com.facebook.android",
                "com.yandex.android",
                "com.posthog",
                "io.heap",
                // AI/ML (CLAUDE.md "No AI/ML in the app"; QR decoding uses ZXing).
                "com.google.mlkit",
                "com.google.android.odml",
                "org.tensorflow",
                "com.google.ai.edge",
                "com.google.mediapipe",
            )
    }
}
