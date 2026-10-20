import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.ProjectDependency
import org.gradle.kotlin.dsl.register
import org.gradle.language.base.plugins.LifecycleBasePlugin
import pl.thelpy.convention.boundaries.CheckModuleBoundariesTask
import pl.thelpy.convention.boundaries.isProductionConfiguration

/**
 * Root-only plugin: registers `checkModuleBoundaries`, which validates the production project dependencies of
 * every module against the allowed graph, and makes each module's `check` depend on it (T-006).
 */
class ModuleBoundariesConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        require(target == target.rootProject) { "thelpy.module.boundaries must be applied to the root project" }
        with(target) {
            val checkTask =
                tasks.register<CheckModuleBoundariesTask>("checkModuleBoundaries") {
                    group = LifecycleBasePlugin.VERIFICATION_GROUP
                    description = "Checks production project dependencies against the module graph (CLAUDE.md)."
                    edges.set(
                        provider {
                            subprojects
                                .flatMap { module ->
                                    module.configurations
                                        .filter { isProductionConfiguration(it.name) }
                                        .flatMap { configuration ->
                                            configuration.dependencies
                                                .withType(ProjectDependency::class.java)
                                                .map { "${module.path}|${configuration.name}|${it.path}" }
                                        }
                                }.distinct()
                        },
                    )
                    jvmModules.set(
                        provider {
                            subprojects
                                .filter { it.pluginManager.hasPlugin("org.jetbrains.kotlin.jvm") }
                                .map { it.path }
                                .toSet()
                        },
                    )
                    androidModules.set(
                        provider {
                            subprojects
                                .filter {
                                    it.pluginManager.hasPlugin("com.android.application") ||
                                        it.pluginManager.hasPlugin("com.android.library")
                                }.map { it.path }
                                .toSet()
                        },
                    )
                    report.set(layout.buildDirectory.file("reports/module-boundaries.txt"))
                }

            subprojects {
                plugins.withType(LifecycleBasePlugin::class.java) {
                    tasks.named(LifecycleBasePlugin.CHECK_TASK_NAME) { dependsOn(checkTask) }
                }
            }
        }
    }
}
