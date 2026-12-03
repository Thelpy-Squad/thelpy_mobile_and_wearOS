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
 * reading starts it again. The model parses once, lazily. When the model cannot be loaded, or the loop fails, the
 * runner stays off until the process ends. [erase] empties the buffer, the person baseline on disk, the wear and
 * heart-rate times and the verdict queue; the parsed model stays. The listener, the loop, the steps, the engine and
 * the erase are one class by design (one contract, one lock order), hence the TooManyFunctions suppression.
 */
@Suppress("TooManyFunctions")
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

            /**
             * A loop further behind its next step than this (the clock jumped ahead, or the process slept) starts again
             * from the clock instead of catching up; a clock that went back past the next step does the same.
             */
            const val MAX_CATCH_UP_MS: Long = 180_000L

            /** Readings the loop holds before it drops the oldest: about 4 minutes of all the sensors. */
            const val MAX_PENDING: Int = 60_000

            private const val MINUTE_MS: Long = 60_000L
            private const val NANOS_PER_MS: Double = 1_000_000.0
            private const val DECIMAL_SCALE: Double = 10.0
            private const val DEFAULT_MIN_PRIOR: Int = 5
            private const val PDEV_PREFIX: String = "pdev-"

            /** [x] rounded to one decimal (`Math.round`, half up): the precision of a heart rate on the wire. */
            private fun roundOneDecimal(x: Double): Double = Math.round(x * DECIMAL_SCALE) / DECIMAL_SCALE

            /** The first multiple of [STEP_MS] at or after [ms]. */
            private fun ceilToStep(ms: Long): Long = Math.floorDiv(ms + STEP_MS - 1, STEP_MS) * STEP_MS

            /** The first step a loop computes: after the last one already done, and never one long past. */
            private fun firstStepMs(
                lastStepMs: Long?,
                nowMs: Long,
            ): Long = maxOf(lastStepMs?.plus(STEP_MS) ?: Long.MIN_VALUE, ceilToStep(nowMs - LAG_MS))
        }

        /** The loaded model: its stepper, the store it writes and the baseline that erase replaces. */
        private class Engine(
            val spec: ModelSpec,
            val stepper: ArousalStepper,
            val store: PdevStore,
            val baseline: PersonBaseline,
        )

        /** Guards [pending], [running], [lastArrivalMs], [windowStartMs] and [droppedReadings]: held only briefly. */
        private val lock = Any()
        private val pending = ArrayDeque<Pair<SensorReading, Long>>()
        private var running = false

        /** Set by every reading (before a loop can run): the idle stop measures from it. */
        private var lastArrivalMs: Long = 0L

        /** Readings dropped: the oldest ones when [pending] is full, and any the buffer could not take. */
        private var droppedReadings = 0

        /**
         * The warm-up: a step is computed only when its whole window [t - 150 s, t) is at or after this. Set when a
         * loop starts, on a clock jump and on erase. Known difference from the replay: the replay scores the first
         * steps of a recording on partial windows; the watch does not, after every (re)start, clock jump and delete.
         */
        private var windowStartMs: Long = 0L

        /** Guards everything below: the buffer, the times, the engine, the counters. */
        private val stateMutex = Mutex()
        private val buffer = RawBuffer()

        /**
         * Arrival minutes of the readings that write a raw row: the wear flag (spec 2.4). The worn minute is the
         * arrival minute read from the injected clock in [onReading], a few ms after `RawRecorder.add` read it, so a
         * reading at a minute edge can land in the neighbouring minute. A minute whose raw file failed (disk full)
         * still counts as worn here, but has no file in the replay.
         */
        private val minuteStarts = TreeSet<Long>()

        /** Timestamps of the valid heart-rate readings: onWrist (spec 2.7). */
        private val heartRateTimes = TreeSet<Long>()
        private var lastStepMs: Long? = null

        /** The parsed model: read once per process, kept across erase. */
        private var spec: ModelSpec? = null
        private var engine: Engine? = null

        /** Written under [stateMutex], read by the listener without it: a model that failed stays off. */
        @Volatile
        private var disabled = false
        private var computed = 0
        private var warmingUp = 0
        private var skipped = 0
        private var failed = 0
        private var clockJumps = 0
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
                    if (pending.size >= MAX_PENDING) {
                        pending.removeFirst()
                        droppedReadings++
                    }
                    pending.addLast(reading to arrival)
                    lastArrivalMs = maxOf(lastArrivalMs, arrival)
                    val wasRunning = running
                    running = true
                    if (!wasRunning) windowStartMs = arrival
                    !wasRunning
                }
            if (start) scope.launch(dispatcher) { loop() }
        }

        /**
         * The loop with its failures contained: an exception from the body turns the runner off for this process (the
         * readings are ignored from then on) and is logged by type only. Cancellation stops the loop and is rethrown.
         * Debug-only runner: a failure must not reach the scope or crash the watch, so any exception is contained here.
         */
        @Suppress("TooGenericExceptionCaught")
        private suspend fun loop() {
            try {
                loopBody()
            } catch (e: CancellationException) {
                markStopped()
                throw e
            } catch (e: Exception) {
                disabled = true
                log.debug("arousal runner stopped: ${e.javaClass.simpleName}")
                markStopped()
            }
        }

        /**
         * Re-anchors when the clock jumped, sleeps until the next step is due (at most [STEP_MS] + [LAG_MS] at a
         * time, so a jump is seen soon), then drains the readings and runs the steps due. Stops when idle.
         */
        private suspend fun loopBody() {
            var nextT = stateMutex.withLock { firstStepMs(lastStepMs, clock.millis()) }
            while (true) {
                val now = clock.millis()
                if (clockJumped(nextT, now)) nextT = stateMutex.withLock { reanchor(now) }
                val wait = nextT + LAG_MS - now
                if (wait > 0) {
                    delay(minOf(wait, STEP_MS + LAG_MS))
                    continue
                }
                var added = false
                val loaded =
                    stateMutex.withLock {
                        val engine = ensureEngine() ?: return@withLock false
                        drainPending()
                        var ran = 0L
                        while (ran < MAX_CATCH_UP_MS / STEP_MS && nextT + LAG_MS <= now) {
                            if (runStep(engine, nextT)) added = true
                            nextT += STEP_MS
                            ran++
                        }
                        if (ran > 0) logSteps()
                        true
                    }
                if (!loaded) {
                    synchronized(lock) {
                        pending.clear()
                        running = false
                    }
                    return
                }
                if (added) scope.launch(dispatcher) { verdicts.sendPending() }
                if (idleStop()) {
                    scope.launch(dispatcher) { verdicts.sendPending() }
                    return
                }
            }
        }

        /** Whether the clock went back past the next step, or ran ahead of it by more than [MAX_CATCH_UP_MS]. */
        private fun clockJumped(
            nextT: Long,
            now: Long,
        ): Boolean = now + STEP_MS + LAG_MS < nextT || now - (nextT + LAG_MS) > MAX_CATCH_UP_MS

        /**
         * The clock jumped: the steps restart at the first one due at [now] (nothing is caught up), and the warm-up
         * starts again from [now]. Returns that first step.
         */
        private fun reanchor(now: Long): Long {
            clockJumps++
            log.debug("arousal clock jump: jumps=$clockJumps")
            lastStepMs = null
            synchronized(lock) { windowStartMs = now }
            return ceilToStep(now - LAG_MS)
        }

        /** Ends the loop after a failure: nothing waits, and the readings still queued are dropped. */
        private fun markStopped() {
            synchronized(lock) {
                pending.clear()
                running = false
            }
        }

        /**
         * Moves the waiting readings into the buffer, the arrival minutes and the heart-rate times. A reading the
         * buffer cannot take is dropped and counted; its message may name a value, so it is not logged.
         */
        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        private fun drainPending() {
            val batch = synchronized(lock) { pending.toList().also { pending.clear() } }
            for ((reading, arrival) in batch) {
                try {
                    ReadingMapper.addTo(buffer, reading)
                    if (ReadingMapper.writesRawRow(reading)) {
                        minuteStarts.add(Math.floorDiv(arrival, MINUTE_MS) * MINUTE_MS)
                    }
                    if (ReadingMapper.isValidHeartRate(reading)) heartRateTimes.add(reading.ts.toEpochMilli())
                } catch (e: Exception) {
                    synchronized(lock) { droppedReadings++ }
                }
            }
        }

        /**
         * One step at [t]: computed when its window has a sample or the watch was worn, otherwise skipped. A step whose
         * window starts before [windowStartMs] is not computed at all (warmingUp). The state is trimmed afterwards
         * whatever happened. Returns whether a verdict was queued.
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
                val windowStart = synchronized(lock) { windowStartMs }
                if (t - RawBuffer.WINDOW_MS < windowStart) {
                    warmingUp++
                } else if (!worn && !buffer.hasSamplesIn(t - RawBuffer.WINDOW_MS, t)) {
                    skipped++
                } else {
                    val onWrist = onWrist(t)
                    val result = loaded.stepper.step(buffer, t, worn, onWrist)
                    val computeMs = Math.round(result.computeNanos / NANOS_PER_MS)
                    verdicts.add(
                        WireVerdict(
                            t = t,
                            p = result.probability,
                            fired = result.fired,
                            worn = worn,
                            onWrist = onWrist,
                            imputed = result.imputed,
                            motion = result.motion.takeUnless { it.isNaN() },
                            model = loaded.spec.name,
                            version = loaded.spec.version.orEmpty(),
                            computeMs = computeMs,
                            hrBpm = result.hrBpm.takeIf { it.isFinite() }?.let { roundOneDecimal(it) },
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

        /** The counts of the steps and the readings dropped so far: one line per loop pass that ran steps. */
        private fun logSteps() {
            val dropped = synchronized(lock) { droppedReadings }
            log.debug(
                "arousal steps computed=$computed warmingUp=$warmingUp skipped=$skipped failed=$failed " +
                    "lastComputeMs=$lastComputeMs bufferRows=${buffer.sampleCount} dropped=$dropped",
            )
        }

        /**
         * Spec 2.7: not charging (an unknown battery counts as not charging) and a valid heart rate in [t - 60 s, t).
         */
        private fun onWrist(t: Long): Boolean =
            battery.read()?.charging != true &&
                heartRateTimes.subSet(t - HEART_RATE_WINDOW_MS, t).isNotEmpty()

        /**
         * The engine, loaded on first use. Null once the model has failed to load: never retried in this process. Any
         * failure keeps the runner off; only the exception's type is logged.
         */
        @Suppress("TooGenericExceptionCaught") // Any failure to load the model keeps the runner off (see unusable).
        private fun ensureEngine(): Engine? {
            val loaded = engine
            if (loaded != null || disabled) return loaded
            return try {
                val parsed = spec ?: ModelSpec.parse(model.read()).also { spec = it }
                val store = FilePdevStore(directory.root, parsed.personBaseline?.columns.orEmpty())
                engineOf(parsed, store).also { engine = it }
            } catch (e: Exception) {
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

        /**
         * "Usuń dane z zegarka": forgets the buffer, the times, the baseline on disk and every queued verdict. Loads
         * nothing: the next loop loads the engine again, and the warm-up starts from now.
         */
        override suspend fun erase() {
            stateMutex.withLock {
                synchronized(lock) {
                    pending.clear()
                    windowStartMs = clock.millis()
                }
                buffer.clear()
                minuteStarts.clear()
                heartRateTimes.clear()
                engine = null
                lastStepMs = null
                lastClockResets = 0
                directory.root.listFiles { file -> file.name.startsWith(PDEV_PREFIX) }?.forEach { it.delete() }
            }
            verdicts.clear()
        }
    }
