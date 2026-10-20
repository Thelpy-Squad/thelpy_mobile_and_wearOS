plugins {
    id("thelpy.jvm.library")
    alias(libs.plugins.kover)
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:common"))

    testImplementation(project(":core:testing-jvm"))
}
