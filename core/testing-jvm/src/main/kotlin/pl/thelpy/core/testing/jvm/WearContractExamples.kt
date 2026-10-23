package pl.thelpy.core.testing.jvm

import kotlinx.serialization.KSerializer
import pl.thelpy.core.model.EdaSample
import pl.thelpy.core.model.IbiSample
import pl.thelpy.core.model.MomentMarkEvent
import pl.thelpy.core.model.MotionSample
import pl.thelpy.core.model.SensorBatch
import pl.thelpy.core.model.SensorBatchAck
import pl.thelpy.core.model.ThelpyWireJson
import java.io.File
import java.time.Instant
import java.util.UUID

/**
 * The known watch ↔ phone messages behind the golden fixtures in `contracts/wear` (W-003). Synthetic
 * values only (no persona, no real recording): one 60 s batch from a watch with a random device id (with IBIs sharing
 * a data point's timestamp and an EDA sample without status), a moment mark in the same minute and the ack of the
 * batch. The `:core:model` contract test encodes them with [ThelpyWireJson] and
 * compares byte-for-byte with the files (or records them with `-Pthelpy.recordWearContracts=true`); the phone codec
 * test decodes the files back into them; the `:wear` encode test must use the same values.
 */
public object WearContractExamples {
    /** System property with the absolute path of `contracts/wear` (set by the module's `build.gradle.kts`). */
    public const val DIR_PROPERTY: String = "thelpy.wearContracts"

    /** System property `true` to (re)write the fixtures instead of comparing (`-Pthelpy.recordWearContracts=true`). */
    public const val RECORD_PROPERTY: String = "thelpy.recordWearContracts"

    public const val SENSOR_BATCH_FILE: String = "sensor-batch.example.json"
    public const val MOMENT_MARK_FILE: String = "moment-mark.example.json"
    public const val ACK_FILE: String = "ack.example.json"

    private val BATCH_ID: UUID = UUID.fromString("3b9c6a1e-7d42-4f0a-9e15-6c2d8f4a1b07")
    private val START: Instant = Instant.parse("2026-03-02T08:00:00Z")

    public val batch: SensorBatch =
        SensorBatch(
            batchId = BATCH_ID,
            deviceId = "a7e3f1c2-58d4-4b9e-8f26-0d1c3e5b7a90",
            sentAt = START.plusSeconds(60),
            // One HeartRateSet data point carries one timestamp and 0–4 intervals: IBIs that share a timestamp are the
            // key case (the phone keeps all of them, in list order).
            ibi =
                listOf(
                    IbiSample(START.plusMillis(1_000), ms = 812, status = 0),
                    IbiSample(START.plusMillis(1_000), ms = 798, status = 0),
                    IbiSample(START.plusMillis(2_000), ms = 821, status = 0),
                    IbiSample(START.plusMillis(3_000), ms = 774, status = 1),
                    IbiSample(START.plusMillis(3_000), ms = 790, status = 0),
                ),
            eda =
                listOf(
                    EdaSample(START, value = 2.14f, status = 0),
                    EdaSample(START.plusSeconds(1), value = 2.16f, status = 0),
                    EdaSample(START.plusSeconds(2), value = 2.15f),
                ),
            motion =
                listOf(
                    MotionSample(START, variance = 0.021f),
                    MotionSample(START.plusSeconds(1), variance = 0.034f),
                ),
        )

    public val mark: MomentMarkEvent =
        MomentMarkEvent(id = UUID.fromString("9d4e2b7a-1c63-4f85-b0a9-5e7c3d1f2a46"), ts = START.plusSeconds(42))

    public val ack: SensorBatchAck = SensorBatchAck(batchId = BATCH_ID)

    /** Fixture file name → its exact wire payload (UTF-8, no trailing newline). */
    public fun encoded(): Map<String, String> =
        mapOf(
            SENSOR_BATCH_FILE to encode(SensorBatch.serializer(), batch),
            MOMENT_MARK_FILE to encode(MomentMarkEvent.serializer(), mark),
            ACK_FILE to encode(SensorBatchAck.serializer(), ack),
        )

    /** `contracts/wear`, from [DIR_PROPERTY]. */
    public fun directory(): File {
        val path = checkNotNull(System.getProperty(DIR_PROPERTY)) { "System property $DIR_PROPERTY is not set" }
        return File(path)
    }

    /** The fixture [name] as bytes. */
    public fun read(name: String): ByteArray = File(directory(), name).readBytes()

    /** Writes every fixture from [encoded] (record mode only; the files are committed). */
    public fun record() {
        val dir = directory()
        dir.mkdirs()
        encoded().forEach { (name, json) -> File(dir, name).writeText(json, Charsets.UTF_8) }
    }

    public fun recording(): Boolean = System.getProperty(RECORD_PROPERTY).toBoolean()

    private fun <T> encode(
        serializer: KSerializer<T>,
        value: T,
    ): String = ThelpyWireJson.encodeToString(serializer, value)
}
