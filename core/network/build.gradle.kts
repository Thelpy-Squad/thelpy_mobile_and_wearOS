import org.openapitools.generator.gradle.plugin.tasks.GenerateTask

plugins {
    id("thelpy.android.library")
    id("thelpy.android.hilt")
    id("thelpy.android.test")
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.openapi.generator)
}

android {
    namespace = "pl.thelpy.core.network"
}

val contract = rootDir.resolve("contracts/openapi.yaml")

// Shared contract (SPEC §8), validated in the gate.
openApiValidate {
    inputSpec.set(contract.path)
    recommend.set(true)
}

// DTOs + Retrofit interfaces from the contract (T-022). Output stays in build/ and is never committed.
val openApiOutput = layout.buildDirectory.dir("generated/openapi")
val openApiGenerate =
    tasks.named<GenerateTask>("openApiGenerate") {
        generatorName.set("kotlin")
        library.set("jvm-retrofit2")
        inputSpec.set(contract.path)
        outputDir.set(openApiOutput)
        // Start from an empty directory so files removed from the contract or the ignore list disappear.
        cleanupOutput.set(true)
        packageName.set("pl.thelpy.core.network.generated")
        apiPackage.set("pl.thelpy.core.network.generated.api")
        modelPackage.set("pl.thelpy.core.network.generated.model")
        // Only DTOs, API interfaces and the serializers they need; Retrofit/OkHttp are built by hand (NetworkModule).
        ignoreFileOverride.set(file(".openapi-generator-ignore").path)
        generateApiTests.set(false)
        generateModelTests.set(false)
        generateApiDocumentation.set(false)
        generateModelDocumentation.set(false)
        configOptions.set(
            mapOf(
                "serializationLibrary" to "kotlinx_serialization",
                "useCoroutines" to "true",
                "enumUnknownDefaultCase" to "true",
                "dateLibrary" to "java8",
                "sourceFolder" to "src/main/kotlin",
                "omitGradleWrapper" to "true",
                "omitGradlePluginVersions" to "true",
            ),
        )
    }

android.sourceSets
    .getByName("main")
    .kotlin
    .srcDir(openApiOutput.map { it.dir("src/main/kotlin") })
// Every task that reads main sources (compile, KSP, lint, detekt) must run after generation.
tasks
    .named { it.startsWith("compile") || it.startsWith("ksp") || it.contains("Lint") || it.startsWith("detekt") }
    .configureEach { dependsOn(openApiGenerate) }

// T-040: PrismSmokeTest runs only with -Pthelpy.prismUrl=http://127.0.0.1:4010/ (scripts/mock-server.sh --smoke).
val prismUrl: Provider<String> = providers.gradleProperty("thelpy.prismUrl").orElse("")
tasks.withType<Test>().configureEach {
    inputs.property("thelpy.prismUrl", prismUrl)
    systemProperty("thelpy.prismUrl", prismUrl.get())
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:common"))

    api(libs.retrofit)
    api(libs.okhttp)
    api(libs.kotlinx.serialization.json)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.kotlinx.coroutines.core)

    testImplementation(libs.okhttp.mockwebserver)
}
