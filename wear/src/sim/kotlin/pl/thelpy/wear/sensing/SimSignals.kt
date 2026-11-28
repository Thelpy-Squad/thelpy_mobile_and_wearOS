package pl.thelpy.wear.sensing

import java.time.Duration
import java.time.Instant
import java.util.Random
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/** What a simulated period is (sim flavor). */
internal enum class SimEpisodeKind {
    /** Stress-like: IBI −20 % (higher heart rate, less variability), EDA rise, wrist at rest. */
    STRESS,

    /** Walking: wrist movement (high motion variance) and a higher heart rate. */
    WALK,
}

internal data class SimEpisode(
    val kind: SimEpisodeKind,
    val start: Instant,
    val end: Instant,
)

/**
 * Synthetic signals of the sim flavor (W-009), deterministic for a [seed] and an [origin]: the same pair always gives
 * the same readings. Every 2-hour cycle from [origin] has two walks of 6 minutes (from minute 15–25 and 85–95) and
 * one stress-like episode of 8 minutes (from minute 50–70), so stress comes about every 2 hours and never overlaps a
 * walk. Episodes ramp in and out over 30 s.
 *
 * - HEART_RATE: beats with IBI around 800 ms (slow ±20 ms wave, Gaussian noise 25 ms), −20 % in stress (with less
 *   noise), −25 % while walking; one data point per second carrying the intervals of the beats in that second
 *   (status 0), and the current heart rate in bpm with HEART_RATE_STATUS 1 (a watch on the wrist).
 * - EDA: one value per second, a slowly drifting level around 2 µS, +0.6 µS in stress (status 0).
 * - ACCELEROMETER: 25 Hz, gravity on z with small noise; walking adds a 1.8 Hz swing.
 *
 * Sequential: [readingsUntil] continues where the previous call ended. Not thread-safe.
 */
@Suppress("MagicNumber") // Signal shapes are data.
internal class SimSignals(
    private val seed: Long,
    private val origin: Instant,
) {
    private val random = Random(seed)
    private val cycles = mutableMapOf<Long, List<SimEpisode>>()

    /** Readings up to here have been produced. */
    var cursor: Instant = origin
        private set

    private var hrPointAt: Instant = origin.plus(HR_INTERVAL)
    private var currentIbi: Int = nextIbi(origin)
    private var nextBeatAt: Instant = origin.plusMillis(currentIbi.toLong())
    private var edaAt: Instant = origin
    private var edaLevel: Double = REST_EDA
    private var accelAt: Instant = origin

    /** Every reading with a timestamp in [cursor, until), in time order. */
    fun readingsUntil(until: Instant): List<SensorReading> {
        if (!until.isAfter(cursor)) return emptyList()
        val out = ArrayList<SensorReading>()
        heartRate(until, out)
        eda(until, out)
        accelerometer(until, out)
        cursor = until
        return out.sortedBy { it.ts }
    }

    /** Jumps to [instant] without producing what lies between (the watch was off the wrist or asleep). */
    fun skipTo(instant: Instant) {
        if (!instant.isAfter(cursor)) return
        cursor = instant
        hrPointAt = instant.plus(HR_INTERVAL)
        currentIbi = nextIbi(instant)
        nextBeatAt = instant.plusMillis(currentIbi.toLong())
        edaAt = instant
        accelAt = instant
    }

    /** Episodes that start before [until], in time order. */
    fun episodes(until: Instant): List<SimEpisode> {
        val lastCycle = Duration.between(origin, until).toMillis() / CYCLE.toMillis()
        return (0..lastCycle).flatMap { cycle(it) }.filter { it.start.isBefore(until) }
    }

    private fun heartRate(
        until: Instant,
        out: MutableList<SensorReading>,
    ) {
        while (hrPointAt.isBefore(until)) {
            val ibis = ArrayList<Int>(MAX_IBIS_PER_POINT)
            while (!nextBeatAt.isAfter(hrPointAt)) {
                ibis += currentIbi
                currentIbi = nextIbi(nextBeatAt)
                nextBeatAt = nextBeatAt.plusMillis(currentIbi.toLong())
            }
            out +=
                HrReading(
                    hrPointAt,
                    ibiMs = ibis,
                    ibiStatus = List(ibis.size) { IBI_STATUS_OK },
                    bpm = (MILLIS_PER_MINUTE / currentIbi).roundToInt(),
                    hrStatus = HR_STATUS_OK,
                )
            hrPointAt = hrPointAt.plus(HR_INTERVAL)
        }
    }

    private fun eda(
        until: Instant,
        out: MutableList<SensorReading>,
    ) {
        while (edaAt.isBefore(until)) {
            edaLevel += (REST_EDA - edaLevel) * EDA_PULL + random.nextGaussian() * EDA_DRIFT
            val value = edaLevel + level(edaAt, SimEpisodeKind.STRESS) * STRESS_EDA_RISE
            out += EdaReading(edaAt, value = (value + random.nextGaussian() * EDA_NOISE).toFloat(), status = 0)
            edaAt = edaAt.plus(EDA_INTERVAL)
        }
    }

    private fun accelerometer(
        until: Instant,
        out: MutableList<SensorReading>,
    ) {
        while (accelAt.isBefore(until)) {
            val walk = level(accelAt, SimEpisodeKind.WALK)
            val phase = 2 * PI * WALK_STEP_HZ * Duration.between(origin, accelAt).toMillis() / MILLIS_PER_SECOND
            out +=
                AccelReading(
                    ts = accelAt,
                    x = (noise() + walk * WALK_SWING_X * sin(phase)).toFloat(),
                    y = noise().toFloat(),
                    z = (GRAVITY + noise() + walk * WALK_SWING_Z * sin(2 * phase)).toFloat(),
                )
            accelAt = accelAt.plus(ACCEL_INTERVAL)
        }
    }

    private fun noise(): Double = random.nextGaussian() * ACCEL_NOISE

    private fun nextIbi(at: Instant): Int {
        val stress = level(at, SimEpisodeKind.STRESS)
        val walk = level(at, SimEpisodeKind.WALK)
        val minutes = Duration.between(origin, at).toMillis() / MILLIS_PER_MINUTE
        val base = REST_IBI_MS + SLOW_WAVE_MS * sin(2 * PI * minutes / SLOW_WAVE_MINUTES)
        val drop = maxOf(stress * STRESS_IBI_DROP, walk * WALK_IBI_DROP)
        val jitter = REST_JITTER_MS * (1.0 - stress * STRESS_JITTER_CUT)
        return (base * (1.0 - drop) + random.nextGaussian() * jitter).roundToInt().coerceIn(MIN_IBI_MS, MAX_IBI_MS)
    }

    /** 0 outside episodes of [kind], 1 on a plateau, linear over [RAMP] in and out. */
    private fun level(
        at: Instant,
        kind: SimEpisodeKind,
    ): Double {
        val cycle = Duration.between(origin, at).toMillis() / CYCLE.toMillis()
        val ramp = RAMP.toMillis().toDouble()
        return cycle(cycle)
            .filter { it.kind == kind && at.isAfter(it.start) && at.isBefore(it.end) }
            .maxOfOrNull {
                minOf(
                    1.0,
                    Duration.between(it.start, at).toMillis() / ramp,
                    Duration.between(at, it.end).toMillis() / ramp,
                )
            } ?: 0.0
    }

    /** The episodes of one 2-hour cycle; their own random source keeps them independent of the signal's history. */
    private fun cycle(index: Long): List<SimEpisode> =
        cycles.getOrPut(index) {
            val rnd = Random(seed * CYCLE_SEED_PRIME + index)
            val start = origin.plus(CYCLE.multipliedBy(index))

            fun episode(
                kind: SimEpisodeKind,
                fromMinute: Int,
                spreadMinutes: Int,
                length: Duration,
            ): SimEpisode {
                val begin =
                    start.plus(Duration.ofMinutes(fromMinute.toLong())).plusSeconds(
                        rnd.nextInt(spreadMinutes * 60).toLong(),
                    )
                return SimEpisode(kind, begin, begin.plus(length))
            }
            listOf(
                episode(SimEpisodeKind.WALK, fromMinute = 15, spreadMinutes = 10, length = WALK_LENGTH),
                episode(SimEpisodeKind.STRESS, fromMinute = 50, spreadMinutes = 20, length = STRESS_LENGTH),
                episode(SimEpisodeKind.WALK, fromMinute = 85, spreadMinutes = 10, length = WALK_LENGTH),
            )
        }

    companion object {
        val CYCLE: Duration = Duration.ofHours(2)
        val STRESS_LENGTH: Duration = Duration.ofMinutes(8)
        val WALK_LENGTH: Duration = Duration.ofMinutes(6)
        val RAMP: Duration = Duration.ofSeconds(30)

        val HR_INTERVAL: Duration = Duration.ofSeconds(1)
        val EDA_INTERVAL: Duration = Duration.ofSeconds(1)

        /** 25 Hz. */
        val ACCEL_INTERVAL: Duration = Duration.ofMillis(40)

        const val REST_IBI_MS = 800.0
        const val STRESS_IBI_DROP = 0.2
        const val WALK_IBI_DROP = 0.25
        const val REST_EDA = 2.0
        const val STRESS_EDA_RISE = 0.6
        const val GRAVITY = 9.81

        private const val IBI_STATUS_OK = 0

        /** The SDK's HEART_RATE_STATUS of a valid reading (arousal test: the watch's on-wrist check, spec §2.7). */
        private const val HR_STATUS_OK = 1
        private const val MAX_IBIS_PER_POINT = 4
        private const val MIN_IBI_MS = 300
        private const val MAX_IBI_MS = 2000
        private const val REST_JITTER_MS = 25.0
        private const val STRESS_JITTER_CUT = 0.7
        private const val SLOW_WAVE_MS = 20.0
        private const val SLOW_WAVE_MINUTES = 7.0
        private const val EDA_PULL = 0.002
        private const val EDA_DRIFT = 0.004
        private const val EDA_NOISE = 0.01
        private const val ACCEL_NOISE = 0.05
        private const val WALK_STEP_HZ = 1.8
        private const val WALK_SWING_X = 1.2
        private const val WALK_SWING_Z = 3.0
        private const val MILLIS_PER_SECOND = 1_000.0
        private const val MILLIS_PER_MINUTE = 60_000.0
        private const val CYCLE_SEED_PRIME = 1_000_003L
    }
}
