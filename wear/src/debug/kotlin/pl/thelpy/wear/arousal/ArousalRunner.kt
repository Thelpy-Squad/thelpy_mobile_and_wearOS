package pl.thelpy.wear.arousal

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pl.thelpy.core.common.DefaultDispatcher
import pl.thelpy.wear.arousal.engine.ArousalStepper
import pl.thelpy.wear.arousal.engine.FilePdevStore
import pl.thelpy.wear.arousal.engine.ModelSpec
import pl.thelpy.wear.arousal.engine.PdevStore
import pl.thelpy.wear.arousal.engine.PersonBaseline
import pl.thelpy.wear.arousal.engine.RawBuffer
import pl.thelpy.wear.arousal.engine.STEP_INTERVAL_MS
import pl.thelpy.wear.arousal.engine.Worn
import pl.thelpy.wear.di.ApplicationScope
import pl.thelpy.wear.raw.BatteryLevelSource
import pl.thelpy.wear.sensing.RawReadingListener
import pl.thelpy.wear.sensing.SensorReading
import pl.thelpy.wear.service.WatchDataEraser
import java.io.IOException
import java.time.Clock
import java.util.TreeSet
import javax.inject.Inject
import javax.inject.Singleton

/*
 * Arousal field test (debug builds only, D-099): runs the model on the watch's readings. Every step t (a multiple of
 * 30 s) is computed at wall time t + LAG, once the readings it can use have arrived; its verdict goes to the queue.
 * Readings arrive on the collecting coroutine and only queue up under a short lock; the loop drains them and runs the
 * steps under [stateMutex]. Counts and timings are the only thing logged.
 */

/**
 * Arousal field test (debug builds only): the model's steps over the watch's readings. [onReading] is cheap: it queues
 * the reading and starts the step loop when none runs. The loop stops after [IDLE_STOP_MS] without readings; the next
 * reading starts it again. The model loads once, lazily; when it cannot be loaded the runner stays off until the
 * process ends. [erase] empties the buffer, the person baseline, the wear and heart-rate times and the verdict queue.
 */
@Singleton
internal class ArousalRunner
    @Suppress("LongParameterList") // Hilt injects one collaborator per parameter.
    @Inject
    constructor(
        private val clock: Clock,
        @param:DefaultDispatcher private val dispatcher: CoroutineDispatcher,
        @param:ApplicationScope private val scope: CoroutineScope,
        private val model: ArousalModelSource,
        private val directory: ArousalDirectory,
        private val battery: BatteryLevelSource,
        private val verdicts: VerdictQueue,
        private val log: ArousalLog,
    ) : RawReadingListener,
        WatchDataEraser {
        companion object {
            /** Steps are 30 s apart: t is always a multiple of it (the engine's step interval). */
            const val STEP_MS: Long = STEP_INTERVAL_MS

            /**
             * Step t is computed at wall time t + 30 s. Android sensors (AndroidSensorBackend): max report latency 2 s
             * (IMU, HR Raw) and 5 s (pressure, light, steps, platform HR), then ReadingBatcher holds up to 1 s. Samsung
             * SDK: the accelerometer delivers about every 12 s with the screen off and each delivery flushes HR/EDA/PPG
             * at most every 10 s (TrackerFlushThrottle), so a sample can arrive up to ~22 s late. And worn (spec 2.4)
             * needs every raw minute starting before t: the last such minute can start at t − 30 s and first get a
             * reading up to t + 30 s. 30 s covers all of it.
             */
            const val LAG_MS: Long = 30_000L

            /** Without a reading for this long the loop stops; the next reading starts it again. */
            const val IDLE_STOP_MS: Long = 180_000L

            /** The heart-rate window of onWrist: a valid heart rate in [t - 60 s, t). */
            const val HEART_RATE_WINDOW_MS: Long = 60_000L

            /** A reading stamped further ahead of its arrival than this is dropped: it would never be pruned. */
            const val FUTURE_LIMIT_MS: Long = 60_000L

            private const val MINUTE_MS: Long = 60_000L
            private const val NANOS_PER_MS: Double = 1_000_000.0
            private const val DEFAULT_MIN_PRIOR: Int = 5
            private const val PDEV_PREFIX: String = "pdev-"

            /** The first multiple of [STEP_MS] at or after [ms]. */
            private fun ceilToStep(ms: Long): Long = Math.floorDiv(ms + STEP_MS - 1, STEP_MS) * STEP_MS

            /** The first step a loop computes: after the last one already done, and never one long past. */
            private fun firstStepMs(
                lastStepMs: Long?,
                nowMs: Long,
            ): Long = maxOf(lastStepMs?.plus(STEP_MS) ?: Long.MIN_VALUE, ceilToStep(nowMs - LAG_MS))
        }

        /** The loaded model: its spec (for the verdict fields), its stepper and the baseline that erase clears. */
        private class Engine(
            val spec: ModelSpec,
            val stepper: ArousalStepper,
            val store: PdevStore,
            val baseline: PersonBaseline,
        )

        /** Guards [pending], [running] and [lastArrivalMs]: the listener and the loop only take it briefly. */
        private val lock = Any()
        private val pending = ArrayList<Pair<SensorReading, Long>>()
        private var running = false

        /** Set by every reading (before a loop can run): the idle stop measures from it. */
        private var lastArrivalMs: Long = 0L

        /** Guards everything below: the buffer, the times, the engine, the counters. */
        private val stateMutex = Mutex()
        private val buffer = RawBuffer()

        /** Arrival minutes of the readings that write a raw row: the wear flag (spec 2.4). */
        private val minuteStarts = TreeSet<Long>()

        /** Timestamps of the valid heart-rate readings: onWrist (spec 2.7). */
        private val heartRateTimes = TreeSet<Long>()
        private var lastStepMs: Long? = null
        private var engine: Engine? = null

        /** Written under [stateMutex], read by the listener without it: a model that failed stays off. */
        @Volatile
        private var disabled = false
        private var computed = 0
        private var skipped = 0
        private var failed = 0
        private var lastComputeMs = 0L

        /** The clock-reset count last logged (the baseline counts them; a change is logged once). */
        private var lastClockResets = 0

        /** Test hook: whether the step loop is running. */
        internal val isRunning: Boolean
            get() = synchronized(lock) { running }

        override fun onReading(reading: SensorReading) {
            if (disabled) return
            val arrival = clock.millis()
            if (reading.ts.toEpochMilli() > arrival + FUTURE_LIMIT_MS) return
            val start =
                synchronized(lock) {
                    pending.add(reading to arrival)
                    lastArrivalMs = maxOf(lastArrivalMs, arrival)
                    val wasRunning = running
                    running = true
                    !wasRunning
                }
            if (start) scope.launch(dispatcher) { loop() }
        }

        /** Sleeps until the next step is due, drains the readings, runs the steps due, and stops when idle. */
        private suspend fun loop() {
            var nextT = stateMutex.withLock { firstStepMs(lastStepMs, clock.millis()) }
            while (true) {
                val wait = nextT + LAG_MS - clock.millis()
                if (wait > 0) delay(wait)
                val loaded = stateMutex.withLock { ensureEngine() }
                if (loaded == null) {
                    synchronized(lock) {
                        pending.clear()
                        running = false
                    }
                    return
                }
                var added = false
                stateMutex.withLock {
                    drainPending()
                    val now = clock.millis()
                    var ran = 0
                    while (nextT + LAG_MS <= now) {
                        if (runStep(loaded, nextT)) added = true
                        nextT += STEP_MS
                        ran++
                    }
                    if (ran > 0) {
                        log.debug(
                            "arousal steps computed=$computed skipped=$skipped failed=$failed " +
                                "lastComputeMs=$lastComputeMs bufferRows=${buffer.sampleCount}",
                        )
                    }
                }
                if (added) scope.launch(dispatcher) { verdicts.sendPending() }
                if (idleStop()) return
            }
        }

        /** Moves the waiting readings into the buffer, the arrival minutes and the heart-rate times. */
        private fun drainPending() {
            val batch = synchronized(lock) { pending.toList().also { pending.clear() } }
            for ((reading, arrival) in batch) {
                if (ReadingMapper.writesRawRow(reading)) {
                    minuteStarts.add(Math.floorDiv(arrival, MINUTE_MS) * MINUTE_MS)
                }
                ReadingMapper.addTo(buffer, reading)
                if (ReadingMapper.isValidHeartRate(reading)) heartRateTimes.add(reading.ts.toEpochMilli())
            }
        }

        /**
         * One step at [t]: computed when its window has a sample or the watch was worn, otherwise skipped. The state
         * is trimmed afterwards whatever happened. Returns whether a verdict was queued.
         *
         * A failure is counted, never described: the store can throw IOException (disk full) and the runner stays
         * alive, and an exception message may name a value.
         */
        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        private suspend fun runStep(
            loaded: Engine,
            t: Long,
        ): Boolean {
            var added = false
            try {
                val worn = Worn.isWorn(minuteStarts, t)
                if (!worn && !buffer.hasSamplesIn(t - RawBuffer.WINDOW_MS, t)) {
                    skipped++
                } else {
                    val result = loaded.stepper.step(buffer, t, worn)
                    val computeMs = Math.round(result.computeNanos / NANOS_PER_MS)
                    verdicts.add(
                        WireVerdict(
                            t = t,
                            p = result.probability,
                            fired = result.fired,
                            worn = worn,
                            onWrist = onWrist(t),
                            imputed = result.imputed,
                            motion = result.motion.takeUnless { it.isNaN() },
                            model = loaded.spec.name,
                            version = loaded.spec.version.orEmpty(),
                            computeMs = computeMs,
                        ),
                    )
                    computed++
                    lastComputeMs = computeMs
                    added = true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed++
                log.debug("arousal step failed: failed=$failed")
            } finally {
                buffer.prune(t + STEP_MS)
                minuteStarts.headSet(t + STEP_MS - Worn.LOOKBACK_MS).clear()
                heartRateTimes.headSet(t + STEP_MS - HEART_RATE_WINDOW_MS).clear()
                lastStepMs = t
            }
            val resets = loaded.baseline.clockResets
            if (resets != lastClockResets) {
                lastClockResets = resets
                log.debug("arousal baseline clock resets=$resets")
            }
            return added
        }

        /**
         * Spec 2.7: not charging (an unknown battery counts as not charging) and a valid heart rate in [t - 60 s, t).
         */
        private fun onWrist(t: Long): Boolean =
            battery.read()?.charging != true &&
                heartRateTimes.subSet(t - HEART_RATE_WINDOW_MS, t).isNotEmpty()

        /** The engine, loaded on first use. Null once the model has failed to load: never retried in this process. */
        private fun ensureEngine(): Engine? {
            val loaded = engine
            if (loaded != null || disabled) return loaded
            return try {
                val spec = ModelSpec.parse(model.read())
                val store = FilePdevStore(directory.root, spec.personBaseline?.columns.orEmpty())
                engineOf(spec, store).also { engine = it }
            } catch (e: IOException) {
                unusable(e)
            } catch (e: IllegalArgumentException) {
                // ModelSpecException is one of these: a model file that fails the reference's checks.
                unusable(e)
            }
        }

        /** The engine over [store]: the stepper, and the baseline that reads and writes that store. */
        private fun engineOf(
            spec: ModelSpec,
            store: PdevStore,
        ): Engine {
            val columns = spec.personBaseline?.columns.orEmpty()
            val minPrior = spec.personBaseline?.minPrior ?: DEFAULT_MIN_PRIOR
            val baseline = PersonBaseline(columns, minPrior, PersonBaseline.DEFAULT_REFRESH_MS, store)
            return Engine(spec, ArousalStepper(spec, baseline), store, baseline)
        }

        /** Keeps the runner off for this process and logs the exception type only (a message can name a value). */
        private fun unusable(e: Exception): Engine? {
            disabled = true
            log.debug("arousal model not loaded: ${e.javaClass.simpleName}")
            return null
        }

        /** Stops the loop when nothing waits and the last reading is [IDLE_STOP_MS] old; true when it stopped. */
        private fun idleStop(): Boolean =
            synchronized(lock) {
                val idle = pending.isEmpty() && clock.millis() - lastArrivalMs >= IDLE_STOP_MS
                if (idle) running = false
                idle
            }

        /** "Usuń dane z zegarka": forgets the buffer, the times, the baseline on disk and every queued verdict. */
        override suspend fun erase() {
            stateMutex.withLock {
                synchronized(lock) { pending.clear() }
                buffer.clear()
                minuteStarts.clear()
                heartRateTimes.clear()
                val loaded = ensureEngine()
                if (loaded != null) {
                    loaded.store.clear()
                    engine = engineOf(loaded.spec, loaded.store)
                    lastClockResets = 0
                } else {
                    directory.root.listFiles { file -> file.name.startsWith(PDEV_PREFIX) }?.forEach { it.delete() }
                }
                lastStepMs = null
            }
            verdicts.clear()
        }
    }
