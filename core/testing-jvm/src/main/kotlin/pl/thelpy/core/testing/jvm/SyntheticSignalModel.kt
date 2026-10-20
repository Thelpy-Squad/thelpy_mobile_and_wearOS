package pl.thelpy.core.testing.jvm

import pl.thelpy.core.model.EdaSample
import pl.thelpy.core.model.IbiSample
import pl.thelpy.core.model.MotionSample
import pl.thelpy.core.model.SensorBatch
import java.util.UUID

// Converters from synthetic samples to the `:core:model` watch types (D-010: added with T-060).

public fun SyntheticIbiSample.toModel(): IbiSample = IbiSample(ts = ts, ms = ms, status = status)

public fun SyntheticEdaSample.toModel(): EdaSample = EdaSample(ts = ts, value = value)

public fun SyntheticMotionSample.toModel(): MotionSample = MotionSample(ts = ts, variance = variance)

public fun SyntheticSignal.ibiSamples(): List<IbiSample> = ibi.map { it.toModel() }

public fun SyntheticSignal.edaSamples(): List<EdaSample> = eda.map { it.toModel() }

public fun SyntheticSignal.motionSamples(): List<MotionSample> = motion.map { it.toModel() }

/** The whole signal as one batch (deterministic id derived from [batchName]). */
public fun SyntheticSignal.toBatch(
    batchName: String = "synthetic",
    deviceId: String = "synthetic-watch",
): SensorBatch =
    SensorBatch(
        batchId = UUID.nameUUIDFromBytes(batchName.toByteArray(Charsets.UTF_8)),
        deviceId = deviceId,
        sentAt = end,
        ibi = ibiSamples(),
        eda = edaSamples(),
        motion = motionSamples(),
    )
