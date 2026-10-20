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
    // Explicit roots: walking `.gradle/` or `build/` breaks the configuration cache (locked files).
    val roots = listOf("app", "core", "feature", "build-logic")
    // `.claude/**` holds agent git worktrees (full repo copies); walking them stalls the check for minutes.
    val excludes = listOf("**/build/**", "**/generated/**", ".claude/**")
    // .editorconfig mandates LF; also avoids git-attributes lookups during configuration.
    lineEndings = com.diffplug.spotless.LineEnding.UNIX
    kotlin {
        target(roots.map { "$it/**/*.kt" })
        targetExclude(excludes)
        ktlint(ktlintVersion)
    }
    kotlinGradle {
        target(listOf("*.gradle.kts") + roots.map { "$it/**/*.gradle.kts" })
        targetExclude(excludes)
        ktlint(ktlintVersion)
    }
}
