package pl.thelpy.app.debug.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val GOLDEN_PATH = "/arousal/filter_golden.json"

/** The generator writes at least this many sequences; fewer means a truncated file. */
private const val MIN_SEQUENCES = 150
private const val SWITCH_COMBINATIONS = 8

private val COMBO_KEY = Regex("m([01])p([01])c([01])")

/**
 * Parity with the Python replay (replay/filters.py): filter_golden.json holds, for each synthetic verdict sequence, the
 * alert times of every stage and of all 8 switch combinations, computed by generate_filter_golden.py with the real
 * classes. Every mismatch names the sequence and the stage.
 */
class ModelFiltersGoldenTest {
    @Test
    fun everyStageAndSwitchCombinationMatchesThePythonReplay() {
        val sequences = loadSequences()

        assertTrue("only ${sequences.size} golden sequences", sequences.size >= MIN_SEQUENCES)
        for (sequence in sequences) {
            assertSequenceMatches(sequence)
        }
    }

    private fun assertSequenceMatches(sequence: GoldenSequence) {
        val name = sequence.name
        val stages = ModelFilters.stages(sequence.steps)

        assertEquals("$name: scored", sequence.scored, stages.scored)
        assertEquals("$name: fired", sequence.fired, stages.fired)
        assertEquals("$name: raw", sequence.raw, stages.raw)
        assertEquals("$name: persistence", sequence.persistence, stages.persistence)
        assertEquals("$name: mute_persistence", sequence.mutePersistence, stages.mutePersistence)
        assertEquals(
            "$name: mute_persistence_cooldown",
            sequence.mutePersistenceCooldown,
            stages.mutePersistenceCooldown,
        )

        assertEquals("$name: combinations", SWITCH_COMBINATIONS, sequence.combos.size)
        for ((key, expected) in sequence.combos) {
            val switches = key.toSwitches()
            assertEquals("$name: combo $key", expected, ModelFilters.alerts(sequence.steps, switches))
        }
    }

    private fun loadSequences(): List<GoldenSequence> {
        val url = requireNotNull(ModelFiltersGoldenTest::class.java.getResource(GOLDEN_PATH)) { "missing $GOLDEN_PATH" }
        val root = Json.parseToJsonElement(url.readText()).jsonObject
        return root.getValue("sequences").jsonArray.map { it.jsonObject.toGoldenSequence() }
    }
}

/** One golden sequence: its steps as the watch reported them, and the expected output of each stage and combination. */
private class GoldenSequence(
    val name: String,
    val steps: List<FilterStep>,
    val scored: Int,
    val fired: Int,
    val raw: List<Long>,
    val persistence: List<Long>,
    val mutePersistence: List<Long>,
    val mutePersistenceCooldown: List<Long>,
    val combos: Map<String, List<Long>>,
)

private fun JsonObject.toGoldenSequence(): GoldenSequence =
    GoldenSequence(
        name = getValue("name").jsonPrimitive.content,
        steps = getValue("steps").jsonArray.map { it.jsonArray.toStep() },
        scored = getValue("scored").asInt(),
        fired = getValue("fired").asInt(),
        raw = getValue("raw").asLongs(),
        persistence = getValue("persistence").asLongs(),
        mutePersistence = getValue("mute_persistence").asLongs(),
        mutePersistenceCooldown = getValue("mute_persistence_cooldown").asLongs(),
        combos = getValue("combos").jsonObject.mapValues { (_, alerts) -> alerts.asLongs() },
    )

/** A step as the generator writes it: [t_ms, fired (0/1), worn (0/1), probability or null, motion or null]. */
private fun JsonArray.toStep(): FilterStep {
    val values = map { it.jsonPrimitive }
    return FilterStep(
        tMs = values[0].content.toLong(),
        fired = values[1].content == "1",
        worn = values[2].content == "1",
        probability = values[3].nullableDouble(),
        motion = values[4].nullableDouble(),
    )
}

private fun JsonPrimitive.nullableDouble(): Double? = if (this is JsonNull) null else content.toDouble()

private fun JsonElement.asInt(): Int = jsonPrimitive.content.toInt()

private fun JsonElement.asLongs(): List<Long> = jsonArray.map { it.jsonPrimitive.content.toLong() }

/** "m1p0c1" is mute on, persistence off, cooldown on. */
private fun String.toSwitches(): FilterSwitches {
    val match = requireNotNull(COMBO_KEY.matchEntire(this)) { "unknown switch combination $this" }
    val (mute, persistence, cooldown) = match.destructured
    return FilterSwitches(mute = mute == "1", persistence = persistence == "1", cooldown = cooldown == "1")
}
