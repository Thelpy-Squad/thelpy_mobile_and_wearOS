package pl.thelpy.convention.watch

import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import com.android.build.api.variant.BuildConfigField
import com.android.build.api.variant.ResValue
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.withType
import pl.thelpy.convention.demo.DEMO_APP_NAME
import pl.thelpy.convention.demo.DEMO_PROPERTY
import pl.thelpy.convention.demo.DEMO_SOURCE_DIR
import pl.thelpy.convention.demo.demoApplies
import pl.thelpy.convention.demo.demoEnabled
import pl.thelpy.convention.demo.screenRecordingApplies
import pl.thelpy.convention.release.RELEASE_CHECK_BUILD_TYPE

/**
 * Gradle property of the debug-only real-watch switch (D-082): `-Pthelpy.realWatch=true` makes **mockDebug** use the
 * real Galaxy Watch over the Wear Data Layer (listener service, `thelpy_phone` capability, `WearSensorSource`) while
 * the backend stays the mock. Unset or `false`: mockDebug keeps the simulated watch. No other variant is affected.
 */
const val REAL_WATCH_PROPERTY: String = "thelpy.realWatch"

/** Flavor and build type names of `:app` (AndroidApplicationConventionPlugin). */
const val MOCK_FLAVOR: String = "mock"
const val REMOTE_FLAVOR: String = "remote"
const val DEBUG_BUILD_TYPE: String = "debug"

/** Label of mockDebug with the real watch (launcher), so it is not mistaken for remoteDebug (same package). */
const val REAL_WATCH_APP_NAME: String = "Thelpy Mock + zegarek"

/** Where a variant's watch data comes from. */
enum class WatchSource(
    /** `src/<dir>` with the Hilt bindings (and, for [REAL], the manifest and resources) of this source. */
    val sourceDir: String,
) {
    /** `SimulatedSensorSource` and the debug-menu simulator controls (mock flavor default). */
    SIMULATED("mockSimWatch"),

    /** `WearSensorSource`, `WearSensorListenerService`, `thelpy_phone` capability (remote; mockDebug with the switch). */
    REAL("realWatch"),
}

/** Unit tests of the real watch wiring (`WearWiringTest`), run wherever [WatchSource.REAL] is. */
const val REAL_WATCH_TEST_DIR: String = "testRealWatch"

/**
 * Parses [REAL_WATCH_PROPERTY]: unset, blank or `false` → `false`, `true` → `true` (case-insensitive). Anything else
 * fails the build: a typo must not silently build the simulated watch while the developer expects the real one.
 */
fun parseRealWatch(propertyValue: String?): Boolean {
    val value = propertyValue?.trim().orEmpty()
    return when {
        value.isEmpty() || value.equals("false", ignoreCase = true) -> false
        value.equals("true", ignoreCase = true) -> true
        else -> throw GradleException("$REAL_WATCH_PROPERTY must be true or false, got: \"$propertyValue\"")
    }
}

/** `true` only for mockDebug with the property set: the one variant the switch may change. */
fun realWatchSwitchApplies(
    flavor: String?,
    buildType: String?,
    realWatch: Boolean,
): Boolean = realWatch && flavor == MOCK_FLAVOR && buildType == DEBUG_BUILD_TYPE

/**
 * The watch source of a variant: remote always talks to the real watch; mock only with the switch (debug) or in the
 * demo build (mockRelease with `thelpy.demo`, D-103).
 */
fun watchSourceOf(
    flavor: String?,
    buildType: String?,
    realWatch: Boolean,
    demo: Boolean = false,
): WatchSource =
    when {
        flavor == REMOTE_FLAVOR -> WatchSource.REAL
        realWatchSwitchApplies(flavor, buildType, realWatch) -> WatchSource.REAL
        demoApplies(flavor, buildType, demo) -> WatchSource.REAL
        else -> WatchSource.SIMULATED
    }

/**
 * The applicationId a variant must get instead of the flavor's, or `null` to keep it. The Data Layer only delivers
 * between apps with the same package and certificate and the watch app is [baseApplicationId], so mockDebug with the
 * switch drops the `.mock` suffix (it then replaces an installed remoteDebug, same package).
 */
fun applicationIdOverride(
    flavor: String?,
    buildType: String?,
    realWatch: Boolean,
    baseApplicationId: String,
    demo: Boolean = false,
): String? =
    baseApplicationId.takeIf {
        realWatchSwitchApplies(flavor, buildType, realWatch) || demoApplies(flavor, buildType, demo)
    }

/**
 * Wires [WatchSource] per variant through source sets (KSP/Hilt see them like any flavor source): the remote flavor
 * always gets `src/realWatch`; each mock build type gets `src/mockSimWatch`, except mockDebug with the switch, which
 * gets `src/realWatch`. Also `BuildConfig.REAL_WATCH`, the applicationId and label of mockDebug with the switch, and
 * the system property `thelpy.realWatch` for unit tests (BuildConfigTest).
 */
internal fun Project.configureRealWatch(android: ApplicationExtension) {
    val realWatch = parseRealWatch(providers.gradleProperty(REAL_WATCH_PROPERTY).orNull)
    val demo = demoEnabled()
    if (demo) {
        logger.lifecycle(
            "$DEMO_PROPERTY=true: mockRelease is the demo build (real watch, pl.thelpy.app, sample data, D-103).",
        )
    }
    if (realWatch) {
        logger.lifecycle(
            "$REAL_WATCH_PROPERTY=true: mockDebug uses the real watch (applicationId without .mock, D-082).",
        )
    }

    android.apply {
        fun addSources(
            sourceSet: String,
            source: WatchSource,
        ) {
            sourceSets.maybeCreate(sourceSet).apply {
                kotlin.srcDir("src/${source.sourceDir}/kotlin")
                if (source == WatchSource.REAL) {
                    res.srcDir("src/${source.sourceDir}/res")
                    manifest.srcFile("src/${source.sourceDir}/AndroidManifest.xml")
                }
            }
        }

        addSources(REMOTE_FLAVOR, WatchSource.REAL)
        sourceSets.maybeCreate("test${REMOTE_FLAVOR.capitalized()}").kotlin.srcDir("src/$REAL_WATCH_TEST_DIR/kotlin")
        // No mockReleaseCheck variant (ReleaseBuild disables it), so no such source set either.
        (buildTypes.names - RELEASE_CHECK_BUILD_TYPE).forEach { buildType ->
            val mockVariant = MOCK_FLAVOR + buildType.capitalized()
            addSources(mockVariant, watchSourceOf(MOCK_FLAVOR, buildType, realWatch, demo))
            if (demoApplies(MOCK_FLAVOR, buildType, demo)) {
                sourceSets.maybeCreate(mockVariant).kotlin.srcDir("src/$DEMO_SOURCE_DIR/kotlin")
            }
            if (realWatchSwitchApplies(MOCK_FLAVOR, buildType, realWatch)) {
                sourceSets.maybeCreate("test${mockVariant.capitalized()}").kotlin.srcDir(
                    "src/$REAL_WATCH_TEST_DIR/kotlin",
                )
            }
        }
    }

    extensions.configure<ApplicationAndroidComponentsExtension> {
        onVariants { variant ->
            val applies = realWatchSwitchApplies(variant.flavorName, variant.buildType, realWatch)
            variant.buildConfigFields?.put(
                "REAL_WATCH",
                BuildConfigField("boolean", applies.toString(), "mockDebug with -P$REAL_WATCH_PROPERTY=true (D-082)"),
            )
            val baseApplicationId = requireNotNull(android.defaultConfig.applicationId) { "applicationId is not set" }
            val isDemo = demoApplies(variant.flavorName, variant.buildType, demo)
            variant.buildConfigFields?.put(
                "DEMO",
                BuildConfigField("boolean", isDemo.toString(), "mockRelease with -P$DEMO_PROPERTY=true (D-103)"),
            )
            variant.buildConfigFields?.put(
                "SCREEN_RECORDING",
                BuildConfigField(
                    "boolean",
                    screenRecordingApplies(variant.buildType, demo).toString(),
                    "release with -P$DEMO_PROPERTY=true: no FLAG_SECURE (D-104)",
                ),
            )
            if (isDemo) {
                variant.resValues.put(
                    variant.makeResValueKey("string", "app_name"),
                    ResValue(DEMO_APP_NAME, "demo build (D-103)"),
                )
            }
            applicationIdOverride(variant.flavorName, variant.buildType, realWatch, baseApplicationId, demo)?.let {
                variant.applicationId.set(it)
            }
            if (applies) {
                variant.resValues.put(
                    variant.makeResValueKey("string", "app_name"),
                    ResValue(REAL_WATCH_APP_NAME, "mockDebug with the real watch (D-082)"),
                )
            }
        }
    }

    tasks.withType<Test>().configureEach {
        systemProperty(REAL_WATCH_PROPERTY, realWatch.toString())
    }
}

private fun String.capitalized(): String = replaceFirstChar(Char::uppercase)
