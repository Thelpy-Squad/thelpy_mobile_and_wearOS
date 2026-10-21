package pl.thelpy.convention.release

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ApkSizeTest {
    private val entries =
        listOf(
            ApkEntry("classes.dex", 4_000, 4_000),
            ApkEntry("classes2.dex", 1_000, 1_000),
            ApkEntry("lib/arm64-v8a/libsqlcipher.so", 2_000, 2_000),
            ApkEntry("lib/x86_64/libsqlcipher.so", 2_100, 2_100),
            ApkEntry("resources.arsc", 700, 700),
            ApkEntry("res/Zh.ttf", 35, 62),
            ApkEntry("assets/PublicSuffixDatabase.list", 42, 132),
            ApkEntry("META-INF/androidx/room/LICENSE.txt", 3, 10),
            ApkEntry("kotlin/kotlin.kotlin_builtins", 5, 30),
            ApkEntry("AndroidManifest.xml", 3, 12),
        )

    @Test
    fun `entries are grouped by category, largest first`() {
        val lines = apkSizeBreakdown(entries)

        assertEquals(ApkSizeLine("dex", files = 2, storedBytes = 5_000, rawBytes = 5_000), lines.first())
        assertEquals(
            listOf(
                "dex",
                "native x86_64",
                "native arm64-v8a",
                "resources.arsc",
                "assets/",
                "res/",
                "kotlin metadata",
                "META-INF/",
                "other",
            ),
            lines.map { it.category },
        )
        assertEquals(entries.sumOf { it.storedBytes }, lines.sumOf { it.storedBytes })
    }

    @Test
    fun `report names the APK, total and budget`() {
        val report = formatApkSizeReport("app.apk", 13_293_744, 20L * 1024 * 1024, apkSizeBreakdown(entries))

        assertTrue(report.startsWith("APK size report (T-083): app.apk"))
        assertTrue(report.contains("total: 12.68 MiB (13293744 bytes), budget 20.00 MiB"))
        assertTrue(report.lines().any { it.startsWith("dex") })
    }
}
