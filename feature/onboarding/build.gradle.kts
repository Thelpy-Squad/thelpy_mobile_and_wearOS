plugins {
    id("thelpy.android.feature")
}

android {
    namespace = "pl.thelpy.feature.onboarding"
}

dependencies {
    // P04 QR scanning (T-080): CameraX preview + analysis, ZXing decoding on the phone (no Play Services ML Kit).
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.zxing.core)
}
