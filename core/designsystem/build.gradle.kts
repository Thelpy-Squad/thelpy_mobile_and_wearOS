plugins {
    id("thelpy.android.library.compose")
    id("thelpy.android.test")
}

android {
    namespace = "pl.thelpy.core.designsystem"
}

dependencies {
    // ThelpyIcons implementation: Icons.Rounded.* (SPEC §3.3, D-002).
    implementation(libs.androidx.compose.material.icons.extended)
}
