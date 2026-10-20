package pl.thelpy.app.lock

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.core.testing.jvm.TestClock
import java.time.Duration

/** T-071: lock on a cold start and after 5 minutes in the background (TestClock). */
internal class AppLockTest {
    private val clock = TestClock()
    private val lock = AppLock(clock)

    @Test
    fun coldStartIsLocked() {
        assertTrue(lock.locked.value)
    }

    @Test
    fun unlockStaysUnlockedInTheForeground() {
        lock.unlock()
        clock.advanceBy(Duration.ofHours(3))
        lock.onForeground() // no background period: nothing to measure

        assertFalse(lock.locked.value)
    }

    @Test
    fun shortBackgroundKeepsTheAppUnlocked() {
        lock.unlock()
        lock.onBackground()
        clock.advanceBy(Duration.ofMinutes(5).minusSeconds(1))
        lock.onForeground()

        assertFalse(lock.locked.value)
    }

    @Test
    fun fiveMinutesInTheBackgroundLock() {
        lock.unlock()
        lock.onBackground()
        clock.advanceBy(AppLock.BACKGROUND_TIMEOUT)
        lock.onForeground()

        assertTrue(lock.locked.value)
    }

    @Test
    fun theBackgroundPeriodStartsAtTheFirstStop() {
        lock.unlock()
        lock.onBackground()
        clock.advanceBy(Duration.ofMinutes(3))
        lock.onBackground() // a second stop (e.g. another activity) does not restart the period
        clock.advanceBy(Duration.ofMinutes(2))
        lock.onForeground()

        assertTrue(lock.locked.value)
    }

    @Test
    fun eachForegroundEndsThePeriod() {
        lock.unlock()
        lock.onBackground()
        clock.advanceBy(Duration.ofMinutes(4))
        lock.onForeground()
        lock.onBackground()
        clock.advanceBy(Duration.ofMinutes(4))
        lock.onForeground()

        assertFalse(lock.locked.value)
    }

    @Test
    fun aClockThatWentBackwardsLocks() {
        lock.unlock()
        lock.onBackground()
        clock.advanceBy(Duration.ofMinutes(-30))
        lock.onForeground()

        assertTrue(lock.locked.value)
    }

    @Test
    fun configurationChangeDoesNotLock() {
        lock.unlock()
        lock.onBackground()
        lock.onForeground() // stop + start of the recreated activity, same instant

        assertFalse(lock.locked.value)
    }
}
