plugins {
    id("thelpy.android.library")
    id("thelpy.android.hilt")
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.openapi.generator)
}

android {
    namespace = "pl.thelpy.core.network"
}

// Shared contract (SPEC §8). Validated in the gate; code generation is configured in T-022.
openApiValidate {
    inputSpec.set(rootDir.resolve("contracts/openapi.yaml").path)
    recommend.set(true)
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:common"))
}
