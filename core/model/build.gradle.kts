plugins {
    id("thelpy.jvm.library")
    // Watch ↔ phone messages (Watch.kt): one serializer for both ends (W-003).
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    // ThelpyWireJson is part of this module's API (the phone codec and the :wear app use it).
    api(libs.kotlinx.serialization.json)

    testImplementation(project(":core:testing-jvm"))
}

// Golden Data Layer fixtures shared with the :wear app (W-003). WatchWireContractTest compares the encoded examples
// byte-for-byte with them; `-Pthelpy.recordWearContracts=true` (re)writes them instead.
val wearContracts: Directory = rootProject.layout.projectDirectory.dir("contracts/wear")
val recordWearContracts: String = providers.gradleProperty("thelpy.recordWearContracts").getOrElse("false")

tasks.withType<Test>().configureEach {
    inputs
        .files(fileTree(wearContracts))
        .withPathSensitivity(PathSensitivity.RELATIVE)
        .withPropertyName("wearContracts")
    systemProperty("thelpy.wearContracts", wearContracts.asFile.absolutePath)
    systemProperty("thelpy.recordWearContracts", recordWearContracts)
}
