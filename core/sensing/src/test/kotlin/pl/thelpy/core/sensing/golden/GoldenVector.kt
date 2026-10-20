package pl.thelpy.core.sensing.golden

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import pl.thelpy.core.model.Baseline
import pl.thelpy.core.model.SensorWindow
import java.io.File
import java.time.Instant
import java.util.Locale

/**
 * A golden vector: `<name>.csv` with `sensor_window` rows plus `<name>.expected.json` (format in the module README).
 *
 * Windows before [detectFrom] are the baseline history (unless [baseline] is given); windows from [detectFrom] on are
 * passed to `StressDetector.detect`.
 */
internal data class GoldenVector(
    val name: String,
    val description: String,
    val windows: List<SensorWindow>,
    val detectFrom: Instant,
    val baseline: Baseline?,
    val toleranceSeconds: Long,
    val expectedStarts: List<Instant>,
) {
    val history: List<SensorWindow> get() = windows.filter { it.windowStart < detectFrom }
    val detection: List<SensorWindow> get() = windows.filter { it.windowStart >= detectFrom }

    companion object {
        const val CSV_HEADER = "window_start,rmssd,mean_hr,eda_level,motion,valid"
        const val DEFAULT_TOLERANCE_SECONDS = 120L
        private const val BASELINE_DAYS_WHEN_GIVEN = 7

        /** All vectors in [directory], sorted by name. */
        fun loadAll(directory: File): List<GoldenVector> =
            directory
                .listFiles { file -> file.name.endsWith(".csv") }
                .orEmpty()
                .sortedBy { it.name }
                .map { csv -> load(csv, File(directory, csv.name.removeSuffix(".csv") + ".expected.json")) }

        fun load(
            csv: File,
            expectedJson: File,
        ): GoldenVector {
            require(expectedJson.isFile) { "${csv.name}: missing ${expectedJson.name}" }
            val expected = Json.parseToJsonElement(expectedJson.readText()).jsonObject
            val detectFrom = Instant.parse(expected.string("detectFrom"))
            return GoldenVector(
                name = csv.name.removeSuffix(".csv"),
                description = expected["description"]?.jsonPrimitive?.content.orEmpty(),
                windows = readCsv(csv),
                detectFrom = detectFrom,
                baseline = (expected["baseline"] as? JsonObject)?.toBaseline(detectFrom),
                toleranceSeconds = expected["toleranceSeconds"]?.jsonPrimitive?.long ?: DEFAULT_TOLERANCE_SECONDS,
                expectedStarts =
                    (expected["candidates"] as JsonArray).map { Instant.parse(it.jsonObject.string("startedAt")) },
            )
        }

        fun readCsv(file: File): List<SensorWindow> {
            val lines = file.readLines().filter { it.isNotBlank() }
            require(lines.firstOrNull()?.trim() == CSV_HEADER) { "${file.name}: header must be '$CSV_HEADER'" }
            return lines.drop(1).mapIndexed { index, line ->
                val cells = line.split(',').map { it.trim() }
                require(cells.size == CSV_COLUMNS) { "${file.name}:${index + 2}: expected $CSV_COLUMNS columns" }
                SensorWindow(
                    windowStart = Instant.parse(cells[0]),
                    rmssd = cells[1].toNullableDouble(),
                    meanHr = cells[2].toNullableDouble(),
                    edaLevel = cells[3].toNullableDouble(),
                    motion = cells[4].toNullableDouble(),
                    valid = cells[5].toBooleanStrict(),
                )
            }
        }

        fun writeCsv(
            file: File,
            windows: List<SensorWindow>,
        ) {
            val text =
                buildString {
                    append(CSV_HEADER).append('\n')
                    windows.forEach { w ->
                        append(w.windowStart).append(',')
                        append(w.rmssd.format()).append(',')
                        append(w.meanHr.format()).append(',')
                        append(w.edaLevel.format()).append(',')
                        append(w.motion.format()).append(',')
                        append(w.valid).append('\n')
                    }
                }
            file.writeText(text)
        }

        fun writeExpected(
            file: File,
            description: String,
            detectFrom: Instant,
            expectedStarts: List<Instant>,
        ) {
            val json =
                JsonObject(
                    mapOf(
                        "description" to JsonPrimitive(description),
                        "detectFrom" to JsonPrimitive(detectFrom.toString()),
                        "baseline" to JsonNull,
                        "toleranceSeconds" to JsonPrimitive(DEFAULT_TOLERANCE_SECONDS),
                        "candidates" to
                            JsonArray(
                                expectedStarts.map { JsonObject(mapOf("startedAt" to JsonPrimitive(it.toString()))) },
                            ),
                    ),
                )
            file.writeText(prettyJson.encodeToString(JsonObject.serializer(), json) + "\n")
        }

        private const val CSV_COLUMNS = 6

        private val prettyJson = Json { prettyPrint = true }

        private fun JsonObject.string(key: String): String =
            requireNotNull(this[key]?.jsonPrimitive?.content) { "expected.json: missing '$key'" }

        private fun JsonObject.toBaseline(detectFrom: Instant): Baseline =
            Baseline(
                computedAt = detectFrom,
                rmssdMedian = getValue("rmssdMedian").jsonPrimitive.double,
                rmssdMad = getValue("rmssdMad").jsonPrimitive.double,
                hrMedian = getValue("hrMedian").jsonPrimitive.double,
                hrMad = getValue("hrMad").jsonPrimitive.double,
                daysOfData = BASELINE_DAYS_WHEN_GIVEN,
            )

        private fun String.toNullableDouble(): Double? = if (isEmpty()) null else toDouble()

        private fun Double?.format(): String = if (this == null) "" else String.format(Locale.ROOT, "%.3f", this)
    }
}
