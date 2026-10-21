package pl.thelpy.convention.release

import java.util.Locale

/** One APK (zip) entry: path, stored (compressed) size and uncompressed size in bytes. */
internal data class ApkEntry(
    val path: String,
    val storedBytes: Long,
    val rawBytes: Long,
)

internal data class ApkSizeLine(
    val category: String,
    val files: Int,
    val storedBytes: Long,
    val rawBytes: Long,
)

/** Groups APK entries for the size report: dex, native libraries per ABI, resources, assets, metadata, other. */
internal fun apkSizeBreakdown(entries: List<ApkEntry>): List<ApkSizeLine> =
    entries
        .groupBy { category(it.path) }
        .map { (category, group) ->
            ApkSizeLine(category, group.size, group.sumOf { it.storedBytes }, group.sumOf { it.rawBytes })
        }.sortedByDescending { it.storedBytes }

private fun category(path: String): String =
    when {
        path.endsWith(".dex") -> "dex"
        path.startsWith("lib/") -> "native " + path.removePrefix("lib/").substringBefore('/')
        path == "resources.arsc" -> "resources.arsc"
        path.startsWith("res/") -> "res/"
        path.startsWith("assets/") -> "assets/"
        path.startsWith("META-INF/") -> "META-INF/"
        path.startsWith("kotlin/") -> "kotlin metadata"
        else -> "other"
    }

/** Plain-text report (kept as a CI artifact next to the R8 mapping). */
internal fun formatApkSizeReport(
    apkName: String,
    apkBytes: Long,
    maxBytes: Long,
    lines: List<ApkSizeLine>,
): String =
    buildString {
        appendLine("APK size report (T-083): $apkName")
        appendLine("total: ${apkBytes.mib()} ($apkBytes bytes), budget ${maxBytes.mib()}")
        appendLine(String.format(Locale.ROOT, "%-24s %6s %12s %12s", "category", "files", "in APK", "uncompressed"))
        lines.forEach {
            appendLine(
                String.format(
                    Locale.ROOT,
                    "%-24s %6d %12s %12s",
                    it.category,
                    it.files,
                    it.storedBytes.mib(),
                    it.rawBytes.mib(),
                ),
            )
        }
    }

private fun Long.mib(): String = String.format(Locale.ROOT, "%.2f MiB", this / BYTES_PER_MIB)

private const val BYTES_PER_MIB = 1024.0 * 1024.0
