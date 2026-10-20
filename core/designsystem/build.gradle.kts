plugins {
    id("thelpy.android.library.compose")
    id("thelpy.android.test")
}

android {
    namespace = "pl.thelpy.core.designsystem"
}

dependencies {
    // ThelpyIcons: Icons.Rounded.* (SPEC §3.3, D-002). R8 strips the unused icons in release.
    implementation(libs.androidx.compose.material.icons.extended)
}
