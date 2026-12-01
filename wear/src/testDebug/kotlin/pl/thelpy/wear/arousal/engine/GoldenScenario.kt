package pl.thelpy.wear.arousal.engine

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/*
 * Test helper: one golden scenario (golden/index.json) with its raw rows in file order and its reference steps, and the
 * replay that feeds a RawBuffer the way the reference's stream does (rows of the files up to 60 s ahead of each step,
 * then a prune to the next step). Part B and the end-to-end test reuse it.
 */
internal class GoldenScenario(
    val name: String,
    val lightQuirkSteps: Set<Long>,
    private val rawRows: List<GoldenRawRow>,
    val steps: List<GoldenStep>,
) {
    /** The reference values of the step at [tMs]; fails when the scenario has no such step. */
    fun stepAt(tMs: Long): GoldenStep = steps.first { it.tMs == tMs }

    companion object {
        private const val ADDED_AHEAD_MS = 60_000L
        private const val STEP_MS = 30_000L
        private const val WIDE = 3

        /**
         * Calls [onStep] for every step in order. Before step t, the rows of the files with file_ms <= t + 60 s that are
         * not added yet go into one buffer; minuteStarts are the distinct file_ms added so far; then the buffer is pruned
         * to t + 30 s.
         */
        fun replay(
            scenario: GoldenScenario,
            onStep: (tMs: Long, buffer: RawBuffer, minuteStarts: Collection<Long>) -> Unit,
        ) {
            val buffer = RawBuffer()
            val minuteStarts = LinkedHashSet<Long>()
            var next = 0
            for (step in scenario.steps) {
                val t = step.tMs
                while (next < scenario.rawRows.size && scenario.rawRows[next].fileMs <= t + ADDED_AHEAD_MS) {
                    val row = scenario.rawRows[next]
                    addRow(buffer, row)
                    minuteStarts.add(row.fileMs)
                    next++
                }
                onStep(t, buffer, minuteStarts)
                buffer.prune(t + STEP_MS)
            }
        }

        private fun addRow(
            buffer: RawBuffer,
            row: GoldenRawRow,
        ) {
            if (row.stream.width == WIDE) {
                buffer.add3(row.stream, row.tsMs, row.values[0], row.values[1], row.values[2])
            } else {
                buffer.add1(row.stream, row.tsMs, row.values[0])
            }
        }

        /** Every scenario listed in golden/index.json, in its order. */
        fun loadAll(): List<GoldenScenario> {
            val index = GoldenFiles.json("index.json").jsonObject
            return index.getValue("scenarios").jsonArray.map { load(it.jsonObject) }
        }

        private fun load(meta: JsonObject): GoldenScenario {
            val name = meta.getValue("name").jsonPrimitive.content
            val quirks =
                meta
                    .getValue("light_quirk_steps")
                    .jsonArray
                    .map { it.jsonPrimitive.long }
                    .toSet()
            return GoldenScenario(
                name = name,
                lightQuirkSteps = quirks,
                rawRows = readRaw("$name.raw.csv.gz"),
                steps = readSteps("$name.steps.csv.gz"),
            )
        }

        /** The rows of a raw file: file_ms, stream, ts, then v0..v2; a one-value stream reads v0 only. */
        private fun readRaw(file: String): List<GoldenRawRow> =
            GoldenFiles
                .text(file)
                .lineSequence()
                .drop(1)
                .filter { it.isNotBlank() }
                .map { line ->
                    val cells = line.split(",")
                    val stream = RawStream.entries.first { it.fileName == cells[1] }
                    GoldenRawRow(
                        fileMs = cells[0].toDouble().toLong(),
                        stream = stream,
                        tsMs = cells[2].toDouble().toLong(),
                        values = DoubleArray(stream.width) { cells[3 + it].toDouble() },
                    )
                }.toList()

        /** The reference steps: one row per step, cells by the header's names; NaN cells are NaN. */
        private fun readSteps(file: String): List<GoldenStep> {
            val lines =
                GoldenFiles
                    .text(file)
                    .lineSequence()
                    .filter { it.isNotBlank() }
                    .toList()
            val names = lines.first().split(",")
            return lines.drop(1).map { line ->
                val cells = line.split(",")
                val values = names.indices.associate { names[it] to cells[it].toDouble() }
                GoldenStep(tMs = values.getValue("t").toLong(), values = values)
            }
        }
    }
}

/** One raw row of a golden file: the minute it was written in, its stream, its ts and its values. */
internal class GoldenRawRow(
    val fileMs: Long,
    val stream: RawStream,
    val tsMs: Long,
    val values: DoubleArray,
)

/** The reference values of one step, by column name ("t" is the step's epoch ms). */
internal class GoldenStep(
    val tMs: Long,
    private val values: Map<String, Double>,
) {
    /** The value of column [name]. */
    operator fun get(name: String): Double = values.getValue(name)

    /** Whether the step has column [name]. */
    fun has(name: String): Boolean = values.containsKey(name)
}
