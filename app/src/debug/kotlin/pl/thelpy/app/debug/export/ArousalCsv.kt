package pl.thelpy.app.debug.export

import pl.thelpy.core.model.BatterySample
import pl.thelpy.core.model.ModelVerdict
import pl.thelpy.core.model.Moment
import pl.thelpy.core.model.RawWatchFile
import pl.thelpy.core.model.SurveyResponse
import java.math.BigDecimal
import java.time.Instant
import java.time.temporal.ChronoUnit

/** The `manifest.csv` row: when the export was written, by which app, the flag, the install day, the retention. */
internal data class ExportManifest(
    val exportedAt: Instant,
    val appVersion: String,
    val branchFlag: Boolean,
    val installAt: Instant?,
    val rawRetentionDays: Int,
)

/**
 * Debug CSV tables of the arousal field test (`uni-ml-project/docs/test-export-format.md`): one header row, rows sorted
 * by their first time column (oldest first), ISO-8601 instants with `Z` and millisecond precision, booleans as
 * `true`/`false`, an empty cell for `null`, numbers with `.`, `\n` line endings.
 */
internal object ArousalCsv {
    const val MANIFEST_HEADER: String = "exported_at,app_version,branch_flag,install_at,raw_retention_days"
    const val MOMENTS_HEADER: String = "id,started_at,source,status,detector_version"
    const val SURVEY_HEADER: String =
        "id,trigger,moment_id,scheduled_at,prompted_at,answered_at,updated_at,arousal,valence"
    const val BATTERY_HEADER: String = "ts,level,charging"
    const val RAW_FILES_HEADER: String = "file_id,window_start,received_at,source_node,bytes,path"
    const val MODEL_VERDICTS_HEADER: String =
        "t,probability,fired,worn,on_wrist,imputed,motion,model_id,model_version,compute_ms,received_at,hr_bpm"

    fun writeManifest(
        manifest: ExportManifest,
        out: Appendable,
    ) {
        out.append(MANIFEST_HEADER).append(NEWLINE)
        row(
            out,
            manifest.exportedAt.iso(),
            manifest.appVersion,
            manifest.branchFlag.toString(),
            manifest.installAt.optional(),
            manifest.rawRetentionDays.toString(),
        )
    }

    /** The app's own moments; descriptions and feelings are private free text and are not written. */
    fun writeMoments(
        moments: List<Moment>,
        out: Appendable,
    ) {
        out.append(MOMENTS_HEADER).append(NEWLINE)
        moments.sortedBy { it.startedAt }.forEach {
            row(out, it.id, it.startedAt.iso(), it.source.name, it.status.name, it.detectorVersion.orEmpty())
        }
    }

    fun writeSurvey(
        responses: List<SurveyResponse>,
        out: Appendable,
    ) {
        out.append(SURVEY_HEADER).append(NEWLINE)
        responses.sortedWith(compareBy<SurveyResponse> { it.scheduledAt ?: Instant.MAX }.thenBy { it.id }).forEach {
            row(
                out,
                it.id,
                it.trigger.name,
                it.momentId.orEmpty(),
                it.scheduledAt.optional(),
                it.promptedAt.optional(),
                it.answeredAt.optional(),
                it.updatedAt.optional(),
                it.arousal?.toString().orEmpty(),
                it.valence?.toString().orEmpty(),
            )
        }
    }

    fun writeBattery(
        samples: List<BatterySample>,
        out: Appendable,
    ) {
        out.append(BATTERY_HEADER).append(NEWLINE)
        samples.sortedBy { it.ts }.forEach { row(out, it.ts.iso(), it.level.toString(), it.charging.toString()) }
    }

    /** [entryName] is the path inside the zip, or `null` when the file is missing on disk (the row is still listed). */
    fun writeRawFiles(
        files: List<RawWatchFile>,
        entryName: (RawWatchFile) -> String?,
        out: Appendable,
    ) {
        out.append(RAW_FILES_HEADER).append(NEWLINE)
        files.sortedWith(compareBy<RawWatchFile> { it.windowStart }.thenBy { it.fileId }).forEach {
            row(
                out,
                it.fileId,
                it.windowStart.iso(),
                it.receivedAt.iso(),
                it.sourceNode,
                it.bytes.toString(),
                entryName(it).orEmpty(),
            )
        }
    }

    /**
     * The watch model's verdicts, one per 30 s step, oldest first. Every verdict is written, on and off the wrist: the
     * `on_wrist` column says which ones the debug filters counted. `hr_bpm`, the last column, is empty when the window
     * had no valid heart rate (and for the verdicts stored before schema 5).
     */
    fun writeModelVerdicts(
        verdicts: List<ModelVerdict>,
        out: Appendable,
    ) {
        out.append(MODEL_VERDICTS_HEADER).append(NEWLINE)
        verdicts.sortedBy { it.t }.forEach {
            row(
                out,
                it.t.iso(),
                it.probability.plain(),
                it.fired.toString(),
                it.worn.toString(),
                it.onWrist.toString(),
                it.imputed.toString(),
                it.motion.plain(),
                it.modelId,
                it.modelVersion,
                it.computeMs?.toString().orEmpty(),
                it.receivedAt.iso(),
                it.hrBpm.plain(),
            )
        }
    }

    private fun row(
        out: Appendable,
        vararg cells: String,
    ) {
        out.append(cells.joinToString(SEPARATOR)).append(NEWLINE)
    }

    private fun Instant.iso(): String = truncatedTo(ChronoUnit.MILLIS).toString()

    private fun Instant?.optional(): String = this?.iso().orEmpty()

    /** A decimal in plain notation (`0.00000010`, not `1.0E-7`), so that readers parse it as a plain number. */
    private fun Double?.plain(): String = this?.let { BigDecimal.valueOf(it).toPlainString() }.orEmpty()

    private const val SEPARATOR = ","
    private const val NEWLINE = '\n'
}
