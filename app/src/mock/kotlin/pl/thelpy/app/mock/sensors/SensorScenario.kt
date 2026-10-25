package pl.thelpy.app.mock.sensors

import pl.thelpy.core.model.EdaSample
import pl.thelpy.core.model.IbiSample
import pl.thelpy.core.model.MotionSample
import pl.thelpy.core.model.SensorBatch
import java.time.Duration
import java.time.Instant
import java.util.Random
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt

/** What happens in a scenario: a stress episode (moment expected) or physical activity (no moment expected). */
internal enum class EpisodeKind { STRESS, ACTIVITY }

/** One episode, [from] relative to the scenario start. */
internal data class SimulatedEpisode(
    val kind: EpisodeKind,
    val from: Duration,
    val length: Duration,
) {
    val until: Duration get() = from.plus(length)
}

/**
 * Sensor scenarios of the simulated watch (SPEC §10.2): IBI around 800 ms with noise, motion periods and stress
 * episodes (IBI −20 %, low RMSSD, EDA rise). Deterministic: the same scenario and start always give the same batches.
 */
@Suppress("MagicNumber") // Scenario timelines are data (minutes and hours).
internal enum class SensorScenario(
    val id: String,
    val duration: Duration,
    val episodes: List<SimulatedEpisode>,
) {
    /** Rest only: no moment. */
    CALM_DAY("calm-day", Duration.ofHours(2), emptyList()),

    /**
     * Three stress episodes of 5 minutes, about an hour or more apart: exactly three moments. The last one starts
     * 10 minutes before the timeline ends, so an accelerated replay (a backlog ending now) still asks about it, while
     * the two older ones are saved silently (W-005: prompts only for moments younger than 15 minutes).
     */
    THREE_MOMENTS(
        "three-moments",
        Duration.ofHours(3),
        listOf(stress(minute = 30), stress(minute = 85), stress(minute = 170)),
    ),

    /** Running for a bus: high heart rate with motion, so the windows are invalid and no moment is detected. */
    BUS_RUN(
        "bus-run",
        Duration.ofHours(1),
        listOf(SimulatedEpisode(EpisodeKind.ACTIVITY, Duration.ofMinutes(20), Duration.ofMinutes(5))),
    ),
    ;

    /** Number of 60 s batches the scenario sends. */
    val batchCount: Int get() = (duration.toMillis() / BATCH_LENGTH.toMillis()).toInt()

    /** The scenario as 60 s watch batches starting at [start] (one per minute, like the watch, SPEC §10.1). */
    fun batches(start: Instant): Sequence<SensorBatch> = SignalGenerator(this, start).batches()

    companion object {
        val BATCH_LENGTH: Duration = Duration.ofSeconds(60)

        fun fromId(id: String): SensorScenario? = entries.firstOrNull { it.id == id }
    }
}

private fun stress(minute: Long): SimulatedEpisode =
    SimulatedEpisode(EpisodeKind.STRESS, Duration.ofMinutes(minute), STRESS_EPISODE_LENGTH)

private val STRESS_EPISODE_LENGTH: Duration = Duration.ofMinutes(5)

/** Generates the beats, EDA and motion samples of a scenario, batch by batch (sequential state, one [Random]). */
private class SignalGenerator(
    private val scenario: SensorScenario,
    private val start: Instant,
) {
    private val random = Random(scenario.id.hashCode().toLong())
    private val batchMillis = SensorScenario.BATCH_LENGTH.toMillis()

    fun batches(): Sequence<SensorBatch> =
        sequence {
            var lastBeatMillis = 0L
            var pendingIbi = nextIbi(0L)
            for (index in 0 until scenario.batchCount) {
                val batchStart = index * batchMillis
                val batchEnd = batchStart + batchMillis
                val ibi = ArrayList<IbiSample>()
                while (lastBeatMillis + pendingIbi < batchEnd) {
                    lastBeatMillis += pendingIbi
                    ibi += IbiSample(start.plusMillis(lastBeatMillis), pendingIbi, IBI_STATUS_OK)
                    pendingIbi = nextIbi(lastBeatMillis)
                }
                val eda = ArrayList<EdaSample>()
                val motion = ArrayList<MotionSample>()
                var t = batchStart
                while (t < batchEnd) {
                    eda += EdaSample(start.plusMillis(t), edaAt(t))
                    motion += MotionSample(start.plusMillis(t), motionAt(t))
                    t += SAMPLE_INTERVAL_MS
                }
                yield(
                    SensorBatch(
                        batchId = UUID.nameUUIDFromBytes("sim:${scenario.id}:$start:$index".toByteArray()),
                        deviceId = DEVICE_ID,
                        sentAt = start.plusMillis(batchEnd),
                        ibi = ibi,
                        eda = eda,
                        motion = motion,
                    ),
                )
            }
        }

    /** Next inter-beat interval after a beat at [atMillis]. */
    private fun nextIbi(atMillis: Long): Int {
        var drop = 0.0
        var jitterFactor = 1.0
        for (episode in scenario.episodes) {
            val level = episode.level(atMillis)
            if (level <= 0.0) continue
            val (episodeDrop, episodeJitter) =
                when (episode.kind) {
                    EpisodeKind.STRESS -> STRESS_IBI_DROP to STRESS_JITTER_FACTOR
                    EpisodeKind.ACTIVITY -> ACTIVITY_IBI_DROP to ACTIVITY_JITTER_FACTOR
                }
            drop = maxOf(drop, episodeDrop * level)
            jitterFactor = minOf(jitterFactor, 1.0 - level * (1.0 - episodeJitter))
        }
        return (REST_IBI_MS * (1.0 - drop) + random.nextGaussian() * REST_JITTER_MS * jitterFactor).roundToInt()
    }

    private fun edaAt(atMillis: Long): Float {
        val rise =
            scenario.episodes
                .filter { it.kind == EpisodeKind.STRESS }
                .maxOfOrNull { it.level(atMillis) * STRESS_EDA_RISE } ?: 0.0
        return (REST_EDA + rise + random.nextGaussian() * EDA_NOISE).toFloat()
    }

    /** Activity moves the wrist from [MOTION_LEAD] before until [MOTION_TAIL] after the heart rate episode. */
    private fun motionAt(atMillis: Long): Float {
        val noise = random.nextGaussian() * MOTION_NOISE
        val active =
            scenario.episodes.any {
                it.kind == EpisodeKind.ACTIVITY &&
                    atMillis >= it.from.minus(MOTION_LEAD).toMillis() &&
                    atMillis < it.until.plus(MOTION_TAIL).toMillis()
            }
        return abs((if (active) ACTIVE_MOTION_VARIANCE else REST_MOTION_VARIANCE) + noise).toFloat()
    }

    /** 0 outside the episode, 1 on its plateau, linear over [RAMP] in and out (keeps beat changes physiological). */
    private fun SimulatedEpisode.level(atMillis: Long): Double {
        val from = from.toMillis()
        val until = until.toMillis()
        val ramp = RAMP.toMillis().toDouble()
        return when {
            atMillis <= from || atMillis >= until -> 0.0
            else -> minOf(1.0, (atMillis - from) / ramp, (until - atMillis) / ramp)
        }
    }

    private companion object {
        const val DEVICE_ID = "simulator"
        const val IBI_STATUS_OK = 0
        const val SAMPLE_INTERVAL_MS = 1_000L

        const val REST_IBI_MS = 800.0
        const val REST_JITTER_MS = 25.0
        const val STRESS_IBI_DROP = 0.2
        const val STRESS_JITTER_FACTOR = 0.3
        const val ACTIVITY_IBI_DROP = 0.3
        const val ACTIVITY_JITTER_FACTOR = 0.4

        const val REST_EDA = 2.0
        const val EDA_NOISE = 0.05
        const val STRESS_EDA_RISE = 0.6

        const val REST_MOTION_VARIANCE = 0.01
        const val ACTIVE_MOTION_VARIANCE = 10.0 // walking on a real watch (D-087), above the rest threshold
        const val MOTION_NOISE = 0.005

        val RAMP: Duration = Duration.ofSeconds(30)
        val MOTION_LEAD: Duration = Duration.ofSeconds(30)
        val MOTION_TAIL: Duration = Duration.ofSeconds(60)
    }
}
