plugins {
    id("thelpy.jvm.library")
    alias(libs.plugins.kover)
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:common"))

    testImplementation(project(":core:testing-jvm"))
    // Golden-test runner reads <name>.expected.json (JsonElement API only, no serialization plugin).
    testImplementation(libs.kotlinx.serialization.json)
}
