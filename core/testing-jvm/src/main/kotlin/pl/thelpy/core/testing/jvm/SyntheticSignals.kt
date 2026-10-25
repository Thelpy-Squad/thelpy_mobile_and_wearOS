package pl.thelpy.core.testing.jvm

import java.time.Duration
import java.time.Instant
import java.util.Random
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * Deterministic synthetic watch signals for pipeline/detector tests (SPEC §10.1, §10.3).
 *
 * The sample types mirror the fields of SPEC §10.1 (`IbiSample`, `EdaSample`, `MotionSample`) without depending on
 * `:core:model` types that do not exist yet; tests map them to the domain types (D-010).
 */

/** One inter-beat interval: beat at [ts], [ms] since the previous beat, watch quality [status] (0 = OK). */
public data class SyntheticIbiSample(
    val ts: Instant,
    val ms: Int,
    val status: Int,
)

/** Electrodermal activity level at [ts] (arbitrary units, µS-like). */
public data class SyntheticEdaSample(
    val ts: Instant,
    val value: Float,
)

/** Accelerometer magnitude variance at [ts]. */
public data class SyntheticMotionSample(
    val ts: Instant,
    val variance: Float,
)

/** A generated recording from [start] to `start + duration`. All lists are sorted by timestamp. */
public data class SyntheticSignal(
    val start: Instant,
    val duration: Duration,
    val ibi: List<SyntheticIbiSample>,
    val eda: List<SyntheticEdaSample>,
    val motion: List<SyntheticMotionSample>,
) {
    public val end: Instant get() = start.plus(duration)
}

/**
 * Builds a deterministic synthetic signal: the same [seed] and configuration always yield equal output.
 *
 * ```
 * val signal = syntheticSignal(duration = Duration.ofMinutes(30), seed = 7) {
 *     stress(from = Duration.ofMinutes(10), length = Duration.ofMinutes(5))
 *     motion(from = Duration.ofMinutes(20), length = Duration.ofMinutes(3))
 *     artefacts(everyNth = 100)
 * }
 * ```
 */
public fun syntheticSignal(
    duration: Duration,
    start: Instant = TestClock.DEFAULT_INSTANT,
    seed: Long = 0L,
    configure: SyntheticSignalBuilder.() -> Unit = {},
): SyntheticSignal = SyntheticSignalBuilder().apply(configure).build(start, duration, seed)

/** Configuration of [syntheticSignal]. Offsets (`from`) are relative to the signal start. */
public class SyntheticSignalBuilder internal constructor() {
    /** Resting inter-beat interval (800 ms ≈ 75 bpm). */
    public var baseIbiMs: Int = 800

    /** Standard deviation of beat-to-beat noise; RMSSD at rest is about `jitter × √2`. */
    public var ibiJitterMs: Double = 25.0

    /** Resting EDA level and its noise. */
    public var edaBase: Float = 2.0f
    public var edaNoise: Float = 0.05f

    /** Resting motion variance and its noise (always ≥ 0). */
    public var restMotionVariance: Float = 0.01f
    public var motionNoise: Float = 0.005f

    /** Period of EDA and motion samples. */
    public var sampleInterval: Duration = Duration.ofSeconds(1)

    /** Linear ramp into and out of every stress episode, so beat-to-beat changes stay physiological (< 20%). */
    public var ramp: Duration = Duration.ofSeconds(30)

    private val stressEpisodes = mutableListOf<StressEpisode>()
    private val motionPeriods = mutableListOf<MotionPeriod>()
    private val gaps = mutableListOf<Window>()
    private var artefactEveryNth: Int = 0
    private var artefactMs: Int = DEFAULT_ARTEFACT_MS

    /**
     * Stress episode: IBI shortened by [ibiDrop] (fraction, 0.2 = −20% ⇒ higher HR), beat-to-beat noise scaled by
     * [jitterFactor] (low RMSSD), EDA raised by [edaRise].
     */
    public fun stress(
        from: Duration,
        length: Duration,
        ibiDrop: Double = DEFAULT_IBI_DROP,
        jitterFactor: Double = DEFAULT_STRESS_JITTER_FACTOR,
        edaRise: Float = DEFAULT_EDA_RISE,
    ) {
        require(ibiDrop in 0.0..MAX_IBI_DROP) { "ibiDrop must be in 0..$MAX_IBI_DROP" }
        require(jitterFactor >= 0.0) { "jitterFactor must be >= 0" }
        stressEpisodes += StressEpisode(Window(from, length), ibiDrop, jitterFactor, edaRise)
    }

    /** Physical activity: motion variance set to [variance] (well above any rest threshold). */
    public fun motion(
        from: Duration,
        length: Duration,
        variance: Float = DEFAULT_ACTIVE_VARIANCE,
    ) {
        motionPeriods += MotionPeriod(Window(from, length), variance)
    }

    /** Every [everyNth] beat reports [ms] (default 2500, outside the accepted 300–2000 ms range). */
    public fun artefacts(
        everyNth: Int,
        ms: Int = DEFAULT_ARTEFACT_MS,
    ) {
        require(everyNth > 0) { "everyNth must be > 0" }
        artefactEveryNth = everyNth
        artefactMs = ms
    }

    /** No samples of any kind in this period (watch off the wrist or out of range). */
    public fun gap(
        from: Duration,
        length: Duration,
    ) {
        gaps += Window(from, length)
    }

    internal fun build(
        start: Instant,
        duration: Duration,
        seed: Long,
    ): SyntheticSignal {
        require(!duration.isNegative && !duration.isZero) { "duration must be > 0" }
        require(baseIbiMs in MIN_BASE_IBI_MS..MAX_BASE_IBI_MS) { "baseIbiMs out of range" }
        require(!sampleInterval.isNegative && !sampleInterval.isZero) { "sampleInterval must be > 0" }
        val random = Random(seed)
        return SyntheticSignal(
            start = start,
            duration = duration,
            ibi = buildIbi(start, duration, random),
            eda = buildPeriodic(start, duration) { ts, offset -> SyntheticEdaSample(ts, edaAt(offset, random)) },
            motion =
                buildPeriodic(start, duration) { ts, offset ->
                    SyntheticMotionSample(ts, motionAt(offset, random))
                },
        )
    }

    private fun buildIbi(
        start: Instant,
        duration: Duration,
        random: Random,
    ): List<SyntheticIbiSample> {
        val result = mutableListOf<SyntheticIbiSample>()
        val endMillis = duration.toMillis()
        var elapsedMillis = 0L
        var beat = 0
        while (true) {
            val offset = Duration.ofMillis(elapsedMillis)
            val stress = stressLevel(offset)
            val drop = stressEpisodes.maxOfOrNull { it.ibiDrop * it.window.level(offset, ramp) } ?: 0.0
            val jitterFactor = stressEpisodes.firstOrNull { it.window.level(offset, ramp) > 0.0 }?.jitterFactor ?: 1.0
            val jitter = ibiJitterMs * (1.0 - stress * (1.0 - jitterFactor))
            val ms = (baseIbiMs * (1.0 - drop) + random.nextGaussian() * jitter).roundToInt()
            elapsedMillis += ms
            if (elapsedMillis > endMillis) break
            beat++
            val beatOffset = Duration.ofMillis(elapsedMillis)
            if (gaps.none { it.contains(beatOffset) }) {
                val reported = if (artefactEveryNth > 0 && beat % artefactEveryNth == 0) artefactMs else ms
                result += SyntheticIbiSample(start.plusMillis(elapsedMillis), reported, IBI_STATUS_OK)
            }
        }
        return result
    }

    private fun <T> buildPeriodic(
        start: Instant,
        duration: Duration,
        sampleAt: (Instant, Duration) -> T,
    ): List<T> {
        val result = mutableListOf<T>()
        var offset = Duration.ZERO
        while (offset <= duration) {
            // Draw before the gap check so the random sequence does not depend on gaps.
            val sample = sampleAt(start.plus(offset), offset)
            if (gaps.none { it.contains(offset) }) result += sample
            offset = offset.plus(sampleInterval)
        }
        return result
    }

    private fun edaAt(
        offset: Duration,
        random: Random,
    ): Float {
        val rise = stressEpisodes.maxOfOrNull { it.edaRise * it.window.level(offset, ramp).toFloat() } ?: 0f
        return (edaBase + rise + random.nextGaussian().toFloat() * edaNoise).coerceAtLeast(0f)
    }

    private fun motionAt(
        offset: Duration,
        random: Random,
    ): Float {
        val noise = abs(random.nextGaussian().toFloat()) * motionNoise
        val active = motionPeriods.firstOrNull { it.window.contains(offset) }
        return (active?.variance ?: restMotionVariance) + noise
    }

    private fun stressLevel(offset: Duration): Double =
        stressEpisodes.maxOfOrNull { it.window.level(offset, ramp) } ?: 0.0

    private data class StressEpisode(
        val window: Window,
        val ibiDrop: Double,
        val jitterFactor: Double,
        val edaRise: Float,
    )

    private data class MotionPeriod(
        val window: Window,
        val variance: Float,
    )

    private data class Window(
        val from: Duration,
        val length: Duration,
    ) {
        val to: Duration get() = from.plus(length)

        fun contains(offset: Duration): Boolean = offset >= from && offset < to

        /** 0 outside, 1 inside, linear over [ramp] at both edges (inside the window). */
        fun level(
            offset: Duration,
            ramp: Duration,
        ): Double =
            when {
                !contains(offset) -> {
                    0.0
                }

                ramp.isZero -> {
                    1.0
                }

                else -> {
                    val rampMillis = ramp.toMillis().toDouble()
                    val sinceStart = offset.minus(from).toMillis() / rampMillis
                    val untilEnd = to.minus(offset).toMillis() / rampMillis
                    minOf(1.0, sinceStart, untilEnd)
                }
            }
    }

    public companion object {
        public const val IBI_STATUS_OK: Int = 0
        public const val DEFAULT_ARTEFACT_MS: Int = 2500
        public const val DEFAULT_IBI_DROP: Double = 0.2
        public const val DEFAULT_STRESS_JITTER_FACTOR: Double = 0.3
        public const val DEFAULT_EDA_RISE: Float = 1.0f

        /** Walking on the first Galaxy Watch 8 recording (median ≈ 10 (m/s²)², D-087), above the rest threshold. */
        public const val DEFAULT_ACTIVE_VARIANCE: Float = 10f
        private const val MAX_IBI_DROP = 0.5
        private const val MIN_BASE_IBI_MS = 300
        private const val MAX_BASE_IBI_MS = 2000
    }
}
