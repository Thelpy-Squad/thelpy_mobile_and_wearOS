import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.withType
import pl.thelpy.convention.configureDetekt
import pl.thelpy.convention.configureKotlinJvm
import pl.thelpy.convention.lib
import pl.thelpy.convention.libs
import pl.thelpy.convention.pluginId

/** Pure Kotlin/JVM module (`:core:model`, `:core:common`, `:core:sensing`, `:core:testing-jvm`), JUnit 5. */
class JvmLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply(libs.pluginId("kotlin-jvm"))
            configureKotlinJvm()
            configureDetekt()

            dependencies {
                add("testImplementation", platform(libs.lib("junit5-bom")))
                add("testImplementation", libs.lib("junit5-jupiter"))
                add("testRuntimeOnly", libs.lib("junit5-platform-launcher"))
                add("testImplementation", libs.lib("kotlinx-coroutines-test"))
            }

            tasks.withType<Test>().configureEach {
                useJUnitPlatform()
            }
        }
    }
}
