plugins {
    id("thelpy.android.library")
    id("thelpy.android.hilt")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "pl.thelpy.core.network"
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:common"))
}
