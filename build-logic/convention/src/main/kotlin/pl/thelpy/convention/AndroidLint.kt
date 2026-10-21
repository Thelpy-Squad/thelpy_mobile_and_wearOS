package pl.thelpy.convention

import com.android.build.api.dsl.Lint
import org.gradle.api.Project

/**
 * Android Lint (T-005): `config/lint/lint.xml` raises Security and Accessibility findings to errors; no baseline,
 * so nothing is grandfathered. Other categories keep their default severities.
 */
internal fun Project.configureThelpyLint(lint: Lint) {
    lint.apply {
        abortOnError = true
        baseline = null
        lintConfig = rootProject.file("config/lint/lint.xml")
        // Lint's unit-test source analysis (lintAnalyze*UnitTest) crashes intermittently with an internal
        // Kotlin FIR error under parallel builds (D-050). Production sources stay fully linted; tests are
        // covered by detekt and Spotless.
        ignoreTestSources = true
    }
}
