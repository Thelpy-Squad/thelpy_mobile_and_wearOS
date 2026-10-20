plugins {
    id("thelpy.android.library")
    id("thelpy.android.hilt")
}

android {
    namespace = "pl.thelpy.core.datastore"
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:common"))
}
