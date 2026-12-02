package pl.thelpy.convention.demo

import com.android.build.api.dsl.ApplicationExtension
import org.gradle.api.GradleException
import org.gradle.api.Project
import pl.thelpy.convention.release.releaseSigningProperties
import pl.thelpy.convention.signing.SHARED_DEBUG_SIGNING_CONFIG

/**
 * Gradle property of the demo build (D-103), for recording the ZPI Day demo: `-Pthelpy.demo=true` turns **mockRelease**
 * of `:app` into a release-looking build that works without a backend and with the real watch: minified release, the
 * mock backend, the real Galaxy Watch, applicationId `pl.thelpy.app`, label "Thelpy", no `FLAG_SECURE` (so the screen
 * can be recorded) and sample data on the first start. It also signs the release builds of `:app` and `:wear` with the
 * debug key, so the two apps share one certificate (Data Layer) and install without a release key. Unset or `false`:
 * nothing changes. A demo build is never shipped.
 */
const val DEMO_PROPERTY: String = "thelpy.demo"

/** Parses [DEMO_PROPERTY] like `thelpy.realWatch`: unset, blank or `false` → `false`, `true` → `true`, else an error. */
fun parseDemo(propertyValue: String?): Boolean {
    val value = propertyValue?.trim().orEmpty()
    return when {
        value.isEmpty() || value.equals("false", ignoreCase = true) -> false
        value.equals("true", ignoreCase = true) -> true
        else -> throw GradleException("$DEMO_PROPERTY must be true or false, got: \"$propertyValue\"")
    }
}

/** `true` only for mockRelease of `:app` with the property set: the one variant the demo changes. */
fun demoApplies(
    flavor: String?,
    buildType: String?,
    demo: Boolean,
): Boolean = demo && flavor == DEMO_FLAVOR && buildType == DEMO_BUILD_TYPE

/**
 * `true` for every release variant of `:app` with the property set (mockRelease and remoteRelease): `FLAG_SECURE` is
 * off, so the screen can be recorded, also against the real backend (D-104). The other demo changes stay
 * mockRelease-only ([demoApplies]).
 */
fun screenRecordingApplies(
    buildType: String?,
    demo: Boolean,
): Boolean = demo && buildType == DEMO_BUILD_TYPE

/** Kotlin sources (sample data) that exist only in the demo build. */
const val DEMO_SOURCE_DIR: String = "demo"

/** Label of the demo build: the real product name, nothing that looks like a test build on the recording. */
const val DEMO_APP_NAME: String = "Thelpy"

private const val DEMO_FLAVOR: String = "mock"
private const val DEMO_BUILD_TYPE: String = "release"

/** Whether this build runs with [DEMO_PROPERTY]. */
internal fun Project.demoEnabled(): Boolean = parseDemo(providers.gradleProperty(DEMO_PROPERTY).orNull)

/**
 * With [DEMO_PROPERTY] and without the `thelpy.signing.*` release key, `release` is signed with the debug key (the
 * shared `thelpy.debugKeystore` if set, else AGP's default debug keystore): the same certificate as the other app's
 * build on this machine, which the Wear Data Layer requires. Call after `configureDebugSigning`.
 */
internal fun Project.configureDemoSigning(android: ApplicationExtension) {
    if (!demoEnabled() || releaseSigningProperties() != null) return
    logger.lifecycle("$DEMO_PROPERTY=true: release builds of $path are signed with the debug key (demo only, D-103).")
    android.apply {
        val debugKey = signingConfigs.findByName(SHARED_DEBUG_SIGNING_CONFIG) ?: signingConfigs.getByName("debug")
        buildTypes.getByName(DEMO_BUILD_TYPE).signingConfig = debugKey
    }
}
