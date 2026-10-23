plugins {
    id("thelpy.wear.application")
}

android {
    namespace = "pl.thelpy.wear"

    defaultConfig {
        // Same as the phone: the Wear Data Layer only delivers between apps with one package and signing cert (B-002).
        applicationId = "pl.thelpy.app"
        versionCode = 1
        versionName = "0.1.0"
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
    implementation(libs.androidx.core.ktx)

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
