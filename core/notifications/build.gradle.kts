plugins {
    id("thelpy.android.library")
    id("thelpy.android.hilt")
}

android {
    namespace = "pl.thelpy.core.notifications"
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:common"))
    implementation(project(":core:designsystem"))
}
