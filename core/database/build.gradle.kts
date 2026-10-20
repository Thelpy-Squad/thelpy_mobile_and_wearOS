plugins {
    id("thelpy.android.library")
    id("thelpy.android.hilt")
    id("thelpy.android.room")
}

android {
    namespace = "pl.thelpy.core.database"
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:common"))
}
