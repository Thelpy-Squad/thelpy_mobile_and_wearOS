package pl.thelpy.app.debug

import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import pl.thelpy.app.di.ClockOverride
import pl.thelpy.core.common.WARSAW_ZONE
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Debug builds only: the app clock is the system clock shifted by [offset], set from the debug menu (SPEC §9.1
 * "clock override"). The offset is persisted in debug-only preferences, so a chosen date survives restarts.
 * Every component reads "now" through this clock, so a change applies everywhere at once (mock fixtures included).
 */
@Singleton
internal class DebugClock private constructor(
    private val base: Clock,
    private val prefs: OffsetStore,
) : Clock() {
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(Clock.system(WARSAW_ZONE), SharedPreferencesOffsetStore(context))

    private val offsetState = MutableStateFlow(prefs.read())

    /** `Duration.ZERO` = system time. */
    val offset: StateFlow<Duration> = offsetState.asStateFlow()

    override fun getZone(): ZoneId = WARSAW_ZONE

    override fun withZone(zone: ZoneId): Clock = ZonedView(this, zone)

    override fun instant(): Instant = base.instant().plus(offsetState.value)

    /** Moves the app clock so that "now" is [target]. */
    fun setTo(target: Instant) {
        setOffset(Duration.between(base.instant(), target))
    }

    fun shiftBy(duration: Duration) {
        setOffset(offsetState.value.plus(duration))
    }

    fun reset() {
        setOffset(Duration.ZERO)
    }

    private fun setOffset(offset: Duration) {
        prefs.write(offset)
        offsetState.value = offset
    }

    /** Same instant as [clock] in another zone (java.time contract of [withZone]). */
    private class ZonedView(
        private val clock: DebugClock,
        private val zone: ZoneId,
    ) : Clock() {
        override fun getZone(): ZoneId = zone

        override fun withZone(zone: ZoneId): Clock = ZonedView(clock, zone)

        override fun instant(): Instant = clock.instant()
    }

    internal interface OffsetStore {
        fun read(): Duration

        fun write(offset: Duration)
    }

    private class SharedPreferencesOffsetStore(
        context: Context,
    ) : OffsetStore {
        private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        override fun read(): Duration = Duration.ofMillis(prefs.getLong(KEY_OFFSET_MS, 0L))

        override fun write(offset: Duration) {
            prefs.edit().putLong(KEY_OFFSET_MS, offset.toMillis()).apply()
        }
    }

    internal companion object {
        private const val PREFS_NAME = "thelpy_debug_clock"
        private const val KEY_OFFSET_MS = "offset_ms"

        /** For tests: a debug clock over [base] with an in-memory offset. */
        fun forTest(base: Clock): DebugClock =
            DebugClock(
                base,
                object : OffsetStore {
                    private var stored = Duration.ZERO

                    override fun read(): Duration = stored

                    override fun write(offset: Duration) {
                        stored = offset
                    }
                },
            )
    }
}

/** Debug builds replace the system clock with [DebugClock] (consumed by `AppModule.clock`). */
@Module
@InstallIn(SingletonComponent::class)
internal interface DebugClockModule {
    @Binds
    @ClockOverride
    fun clockOverride(impl: DebugClock): Clock
}
