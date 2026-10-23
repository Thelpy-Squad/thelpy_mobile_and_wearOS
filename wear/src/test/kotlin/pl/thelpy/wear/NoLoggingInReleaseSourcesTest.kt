package pl.thelpy.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * W-012 / M9 brief §7: no sensor values in release logs. The watch logs nothing at all in the sources a release
 * build can contain (`src/main`, `src/release`, both flavors and their release sets): no `android.util.Log`, Timber,
 * `println`/`print`, `System.out`/`System.err`, `printStackTrace`, `java.util.logging` or SLF4J. This complements
 * detekt (`ForbiddenImport` of `android.util.Log`, `ForbiddenMethodCall` of `print`/`println`), which in the gate
 * covers only the sim debug variant and not a fully qualified `android.util.Log.d(...)`. R8 also strips any `Log`
 * call left in libraries (`proguard-rules.pro`). Debug-only logging, if ever added, belongs in `src/debug` and logs
 * counts and timings only. Comments are not scanned.
 */
class NoLoggingInReleaseSourcesTest {
    private val sourceRoot: File by lazy {
        val path = System.getProperty(SOURCE_ROOT_PROPERTY)
        require(!path.isNullOrBlank()) { "$SOURCE_ROOT_PROPERTY is not set (see wear/build.gradle.kts)" }
        File(path)
    }

    @Test
    fun releaseSourcesCallNoLogger() {
        val sources =
            SHIPPABLE_SOURCE_SETS
                .map { File(sourceRoot, it) }
                .filter(File::isDirectory)
                .flatMap { dir -> dir.walkTopDown().filter { it.isFile && it.extension in setOf("kt", "java") } }
        assertTrue("found ${sources.size} sources under $sourceRoot", sources.size > MIN_EXPECTED_SOURCES)

        val findings =
            sources.flatMap { file ->
                file.readLines().withIndex().mapNotNull { (index, line) ->
                    val code = line.substringBefore("//").trim()
                    if (code.startsWith("*") || code.startsWith("/*")) return@mapNotNull null
                    FORBIDDEN.firstOrNull { it.containsMatchIn(code) }?.let {
                        "${file.relativeTo(sourceRoot).invariantSeparatorsPath}:${index + 1}: $code"
                    }
                }
            }

        assertEquals(emptyList<String>(), findings)
    }

    @Test
    fun thePatternsCatchTheUsualLoggingCalls() {
        val logging =
            listOf(
                "import android.util.Log",
                "android.util.Log.d(TAG, \"ibi=\$ibi\")",
                "Log.i(TAG, value.toString())",
                "Timber.d(\"eda %f\", value)",
                "println(batch)",
                "print(reading)",
                "System.out.println(x)",
                "System.err.print(x)",
                "e.printStackTrace()",
                "java.util.logging.Logger.getLogger(\"x\")",
                "org.slf4j.LoggerFactory.getLogger(X::class.java)",
            )
        val clean = listOf("val catalog = Catalog()", "blueprint(x)", "dialog.show()", "fun logTime() = Unit")

        assertEquals(emptyList<String>(), logging.filter { line -> FORBIDDEN.none { it.containsMatchIn(line) } })
        assertEquals(emptyList<String>(), clean.filter { line -> FORBIDDEN.any { it.containsMatchIn(line) } })
    }

    private companion object {
        const val SOURCE_ROOT_PROPERTY = "thelpy.wearSourceRoot"
        const val MIN_EXPECTED_SOURCES = 40

        /** Source sets that can reach a release APK (not `debug`, not tests). */
        val SHIPPABLE_SOURCE_SETS = listOf("main", "release", "sim", "samsung", "simRelease", "samsungRelease")

        val FORBIDDEN =
            listOf(
                Regex("""\bandroid\.util\.Log\b"""),
                Regex("""\bLog\.(v|d|i|w|e|wtf|println)\("""),
                Regex("""\bTimber\b"""),
                Regex("""(?<![\w.])print(ln)?\("""),
                Regex("""\bSystem\.(out|err)\b"""),
                Regex("""\.printStackTrace\("""),
                Regex("""\bjava\.util\.logging\b"""),
                Regex("""\borg\.slf4j\b"""),
            )
    }
}
