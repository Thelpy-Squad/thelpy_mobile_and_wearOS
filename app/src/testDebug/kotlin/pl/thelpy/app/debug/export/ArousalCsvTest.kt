package pl.thelpy.app.debug.export

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.thelpy.core.model.ModelVerdict
import java.time.Instant

/** `model_verdicts.csv`: header, order, empty cells for nulls, plain decimals and `true`/`false` booleans. */
class ArousalCsvTest {
    private val t0 = Instant.parse("2026-03-05T12:00:00Z")

    /** The written lines, header first, without the trailing empty line. */
    private fun write(vararg verdicts: ModelVerdict): List<String> {
        val out = StringBuilder()
        ArousalCsv.writeModelVerdicts(verdicts.toList(), out)
        return out.toString().lines().filter { it.isNotEmpty() }
    }

    private fun verdict(
        t: Instant,
        probability: Double? = 0.5,
        motion: Double? = null,
        computeMs: Int? = 12,
        fired: Boolean = false,
        worn: Boolean = true,
        onWrist: Boolean = true,
        hrBpm: Double? = null,
    ): ModelVerdict =
        ModelVerdict(
            t = t,
            probability = probability,
            fired = fired,
            worn = worn,
            onWrist = onWrist,
            imputed = 0,
            motion = motion,
            modelId = "app_field",
            modelVersion = "step7-2026-11-25",
            computeMs = computeMs,
            receivedAt = t.plusMillis(1_500),
            hrBpm = hrBpm,
        )

    @Test
    fun headerNamesTheColumnsOfTheFormatDocument() {
        assertEquals(
            "t,probability,fired,worn,on_wrist,imputed,motion,model_id,model_version,compute_ms,received_at,hr_bpm",
            write().single(),
        )
    }

    @Test
    fun rowsAreSortedOldestFirst() {
        val lines = write(verdict(t0.plusSeconds(30)), verdict(t0))

        assertEquals("2026-03-05T12:00:00Z", lines[1].split(",")[0])
        assertEquals("2026-03-05T12:00:30Z", lines[2].split(",")[0])
    }

    @Test
    fun nullsAreEmptyCells() {
        val cells = write(verdict(t0, probability = null, motion = null, computeMs = null)).last().split(",")

        assertEquals("", cells[1]) // probability: no score when not worn
        assertEquals("", cells[6]) // motion
        assertEquals("", cells[9]) // compute_ms
    }

    @Test
    fun aTinyProbabilityIsWrittenInPlainNotation() {
        val cells = write(verdict(t0, probability = 1.0E-7)).last().split(",")

        assertEquals("0.00000010", cells[1])
    }

    @Test
    fun motionKeepsItsFullPrecision() {
        val cells = write(verdict(t0, motion = 12.345678901234)).last().split(",")

        assertEquals("12.345678901234", cells[6])
    }

    @Test
    fun booleansAreTrueOrFalseAndTheOffWristFlagIsWritten() {
        val cells = write(verdict(t0, fired = true, worn = true, onWrist = false)).last().split(",")

        assertEquals("true", cells[2]) // fired
        assertEquals("true", cells[3]) // worn
        assertEquals("false", cells[4]) // on_wrist
    }

    @Test
    fun heartRateIsTheLastCellAndEmptyWhenThereIsNone() {
        val lines = write(verdict(t0, hrBpm = 72.4), verdict(t0.plusSeconds(30), hrBpm = null))

        assertEquals("72.4", lines[1].split(",").last())
        assertEquals("", lines[2].split(",").last())
    }

    @Test
    fun instantsAreIsoWithMilliseconds() {
        val cells = write(verdict(t0)).last().split(",")

        assertEquals("2026-03-05T12:00:00Z", cells[0])
        assertEquals("2026-03-05T12:00:01.500Z", cells[10])
    }
}
