// Plugins are declared here (not applied) so every module and build-logic share one classloader
// and one resolved version of each plugin. Modules apply them through convention plugins (T-002).
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.room) apply false
    alias(libs.plugins.roborazzi) apply false
    alias(libs.plugins.kover) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.spotless)
    alias(libs.plugins.openapi.generator) apply false
    // `checkModuleBoundaries` (T-006): production project dependencies vs. the graph in CLAUDE.md.
    id("thelpy.module.boundaries")
}

// Formatting for the whole repository (T-005): one root `spotlessCheck` / `spotlessApply`.
spotless {
    val ktlintVersion = libs.versions.ktlint.get()
    // Explicit roots, each its own file tree: a root-level pattern target would walk the whole checkout,
    // including `.gradle/` (locked files) and `.claude/worktrees/` (agent worktrees, full repo copies).
    val roots = listOf("app", "core", "feature", "wear", "build-logic")
    val excludes = arrayOf("**/build/**", "**/generated/**", "**/.gradle/**")

    fun sources(pattern: String) =
        roots.map { root ->
            fileTree(root) {
                include(pattern)
                exclude(*excludes)
            }
        }
    // .editorconfig mandates LF; also avoids git-attributes lookups during configuration.
    lineEndings = com.diffplug.spotless.LineEnding.UNIX
    kotlin {
        target(*sources("**/*.kt").toTypedArray())
        ktlint(ktlintVersion)
    }
    kotlinGradle {
        target(files("build.gradle.kts", "settings.gradle.kts"), *sources("**/*.gradle.kts").toTypedArray())
        ktlint(ktlintVersion)
    }
}
