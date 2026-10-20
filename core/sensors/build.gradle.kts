plugins {
    id("thelpy.android.library")
    id("thelpy.android.hilt")
}

android {
    namespace = "pl.thelpy.core.sensors"
}

dependencies {
    // SensorBatch, MomentMarkEvent and WatchConnection are part of this module's API.
    api(project(":core:model"))
    implementation(project(":core:common"))

    api(libs.kotlinx.coroutines.core)
}
