plugins {
    id("thelpy.android.library")
    id("thelpy.android.hilt")
    id("thelpy.android.test")
    alias(libs.plugins.kover)
}

android {
    namespace = "pl.thelpy.core.data"
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:common"))
    implementation(project(":core:network"))
    implementation(project(":core:database"))
    implementation(project(":core:datastore"))
    implementation(project(":core:sensors"))
    implementation(project(":core:sensing"))
    implementation(project(":core:notifications"))
}
