plugins {
    id("thelpy.android.library")
    id("thelpy.android.hilt")
    id("thelpy.android.test")
    // JSON of the watch messages (SPEC §10.1).
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "pl.thelpy.core.sensors"
}

dependencies {
    // SensorBatch, MomentMarkEvent and WatchConnection are part of this module's API.
    api(project(":core:model"))
    implementation(project(":core:common"))

    api(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    // Wearable Data Layer (T-062): the only Play Services dependency allowed in the app, and only here (CLAUDE.md).
    // Brings play-services-base, -basement and -tasks transitively (allowed with it).
    implementation(libs.play.services.wearable)
}
