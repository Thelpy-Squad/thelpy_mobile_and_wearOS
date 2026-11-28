plugins {
    id("thelpy.wear.application")
    // Outbox of pending batches and marks (W-006); schema exported to wear/schemas.
    id("thelpy.android.room")
}

android {
    namespace = "pl.thelpy.wear"

    defaultConfig {
        // Same as the phone: the Wear Data Layer only delivers between apps with one package and signing cert (B-002).
        applicationId = "pl.thelpy.app"
        versionCode = 1
        versionName = "0.1.0"
    }

    // The Samsung SDK's Binder/AIDL internals stay as they are in the minified release (W-012).
    productFlavors.named("samsung") {
        proguardFile("proguard-samsung.pro")
    }

    // Arousal field test (feat/arousal-test): raw sensors and their wake lock exist in debug builds only.
    buildTypes {
        debug {
            buildConfigField("boolean", "AROUSAL_TEST", "true")
        }
        release {
            buildConfigField("boolean", "AROUSAL_TEST", "false")
        }
    }
}

// Samsung Health Sensor SDK (W-001, D-051): a licensed .aar kept out of git (wear/libs/*.aar is gitignored). Without it
// the samsung variants are disabled, so the gate and CI only ever need the sim flavor.
val samsungSensorSdk: File = file("libs/samsung-health-sensor-api-1.4.1.aar")
val samsungSensorSdkPresent: Boolean = samsungSensorSdk.isFile

androidComponents {
    beforeVariants(selector().withFlavor("sensors" to "samsung")) { variant ->
        variant.enable = samsungSensorSdkPresent
    }
}

if (!samsungSensorSdkPresent) {
    logger.info("wear: ${samsungSensorSdk.name} not found, samsung variants are disabled")
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:common"))

    implementation(libs.androidx.activity.compose)
    // Status and permissions screens (W-011): screen view models from the Hilt activity, start effects.
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    // Ongoing Activity of the collection notification (watch face / recents icon, W-009).
    implementation(libs.androidx.wear.ongoing)
    // Wearable Data Layer: the watch's only link, to the nearby phone (W-007). Allowed Play Services dependency
    // (CLAUDE.md); brings play-services-base, -basement and -tasks transitively.
    implementation(libs.play.services.wearable)
    // "Oznacz moment" tile (W-008).
    implementation(libs.androidx.wear.tiles)
    implementation(libs.androidx.wear.protolayout)
    implementation(libs.androidx.wear.protolayout.expression)
    implementation(libs.androidx.wear.protolayout.material3)

    // TestTileClient runs MarkMomentTileService under Robolectric (W-008).
    testImplementation(libs.androidx.wear.tiles.testing)

    if (samsungSensorSdkPresent) {
        "samsungImplementation"(files(samsungSensorSdk))
    }
}

// Golden Data Layer fixtures shared with the phone (W-003): WireContractTest encodes the known messages and compares
// them byte-for-byte with `contracts/wear` (recorded by the :core:model contract test).
val wearContracts: Directory = rootProject.layout.projectDirectory.dir("contracts/wear")

tasks.withType<Test>().configureEach {
    inputs
        .files(fileTree(wearContracts))
        .withPathSensitivity(PathSensitivity.RELATIVE)
        .withPropertyName("wearContracts")
    systemProperty("thelpy.wearContracts", wearContracts.asFile.absolutePath)
}

// W-012: NoLoggingInReleaseSourcesTest scans the sources that can reach a release build for logging calls.
val shippableSources: List<Directory> =
    listOf("main", "release", "sim", "samsung", "simRelease", "samsungRelease").map {
        layout.projectDirectory.dir("src/$it")
    }

tasks.withType<Test>().configureEach {
    inputs
        .files(shippableSources.map { fileTree(it) })
        .withPathSensitivity(PathSensitivity.RELATIVE)
        .withPropertyName("shippableSources")
    systemProperty(
        "thelpy.wearSourceRoot",
        layout.projectDirectory
            .dir("src")
            .asFile.absolutePath,
    )
}

// Arousal field test (D-099): ArousalModelNotInReleaseTest also reads src/debug (where the model must be declared).
tasks.withType<Test>().configureEach {
    inputs
        .files(fileTree(layout.projectDirectory.dir("src/debug")))
        .withPathSensitivity(PathSensitivity.RELATIVE)
        .withPropertyName("debugSources")
}

// W-012: release unit tests run the release guards only (merged release manifest, release DI bindings, wire format);
// every other test already runs on the debug variants. Compose UI and screenshot tests cannot run here: the
// ComponentActivity they host content in is registered by ui-test-manifest, a debug-only dependency.
val releaseTests =
    listOf(
        "pl.thelpy.wear.MergedManifestTest",
        "pl.thelpy.wear.ReleaseManifestTest",
        "pl.thelpy.wear.ReleaseBindingsTest",
        "pl.thelpy.wear.NoLoggingInReleaseSourcesTest",
        "pl.thelpy.wear.link.WireContractTest",
        // Arousal field test (D-099): the on-watch model is debug-only.
        "pl.thelpy.wear.ReleaseArousalTest",
        "pl.thelpy.wear.ArousalModelNotInReleaseTest",
    )
tasks.withType<Test>().named { it.endsWith("ReleaseUnitTest") }.configureEach {
    val expectedClasses = releaseTests.toList()
    val junitXml = reports.junitXml.outputLocation
    filter { expectedClasses.forEach(::includeTestsMatching) }
    // A renamed or moved test class must not silently drop out of the release check.
    doLast {
        val results = junitXml.get().asFile
        val missing = expectedClasses.filterNot { File(results, "TEST-$it.xml").isFile }
        check(missing.isEmpty()) { "Release tests did not run on $name: $missing" }
    }
}
