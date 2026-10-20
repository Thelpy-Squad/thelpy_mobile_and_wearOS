package pl.thelpy.core.testing.jvm

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** Business zone of the app (CLAUDE.md "Time"). */
public val WARSAW: ZoneId = ZoneId.of("Europe/Warsaw")

/**
 * Mutable [Clock] for tests. Defaults to [DEFAULT_INSTANT] in [WARSAW].
 *
 * [withZone] returns a view that shares the same mutable instant, so code that re-zones the injected clock
 * still sees [advanceBy] and [setTo].
 */
public class TestClock private constructor(
    private val state: State,
    private val zoneId: ZoneId,
) : Clock() {
    public constructor(initial: Instant = DEFAULT_INSTANT, zone: ZoneId = WARSAW) : this(State(initial), zone)

    /** Wall clock in Warsaw (or the given zone), resolved with `ZonedDateTime.of` rules for DST gaps/overlaps. */
    public constructor(
        localDateTime: LocalDateTime,
        zone: ZoneId = WARSAW,
    ) : this(ZonedDateTime.of(localDateTime, zone).toInstant(), zone)

    override fun getZone(): ZoneId = zoneId

    override fun withZone(zone: ZoneId): Clock = if (zone == zoneId) this else TestClock(state, zone)

    override fun instant(): Instant = state.current

    /** Moves time forward (or backward for a negative duration). */
    public fun advanceBy(duration: Duration) {
        state.current = state.current.plus(duration)
    }

    public fun setTo(instant: Instant) {
        state.current = instant
    }

    /** Sets the wall clock in this clock's zone. */
    public fun setTo(localDateTime: LocalDateTime) {
        state.current = ZonedDateTime.of(localDateTime, zoneId).toInstant()
    }

    public fun localDateTime(): LocalDateTime = LocalDateTime.ofInstant(state.current, zoneId)

    override fun equals(other: Any?): Boolean = other is TestClock && other.state === state && other.zoneId == zoneId

    override fun hashCode(): Int = System.identityHashCode(state) * HASH_MULTIPLIER + zoneId.hashCode()

    override fun toString(): String = "TestClock[${state.current}, $zoneId]"

    private class State(
        @Volatile var current: Instant,
    )

    public companion object {
        /** Monday 2026-03-02 09:00 in Warsaw (CET, UTC+1): a plain weekday far from DST changes. */
        public val DEFAULT_INSTANT: Instant = Instant.parse("2026-03-02T08:00:00Z")

        private const val HASH_MULTIPLIER = 31
    }
}
