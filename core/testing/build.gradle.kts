plugins {
    id("thelpy.android.library")
}

android {
    namespace = "pl.thelpy.core.testing"
}

dependencies {
    api(project(":core:testing-jvm"))
    implementation(project(":core:model"))
    implementation(project(":core:common"))
}
