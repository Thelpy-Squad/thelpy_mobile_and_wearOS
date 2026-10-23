plugins {
    id("thelpy.android.library")
    id("thelpy.android.hilt")
    id("thelpy.android.test")
}

android {
    namespace = "pl.thelpy.core.sensors"
}

dependencies {
    // SensorBatch, MomentMarkEvent and WatchConnection are part of this module's API.
    api(project(":core:model"))
    implementation(project(":core:common"))

    api(libs.kotlinx.coroutines.core)
    // JSON of the watch messages (SPEC §10.1): the @Serializable types and ThelpyWireJson live in :core:model (W-003).
    implementation(libs.kotlinx.serialization.json)
    // Wearable Data Layer (T-062): the only Play Services dependency allowed in the app, and only here (CLAUDE.md).
    // Brings play-services-base, -basement and -tasks transitively (allowed with it).
    implementation(libs.play.services.wearable)
}

// The phone decodes the golden watch messages shared with :wear (W-003, WatchContractFixturesTest).
val wearContracts: Directory = rootProject.layout.projectDirectory.dir("contracts/wear")

tasks.withType<Test>().configureEach {
    inputs
        .files(fileTree(wearContracts))
        .withPathSensitivity(PathSensitivity.RELATIVE)
        .withPropertyName("wearContracts")
    systemProperty("thelpy.wearContracts", wearContracts.asFile.absolutePath)
}
