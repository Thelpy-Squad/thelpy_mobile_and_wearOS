package pl.thelpy.app.lock

import androidx.annotation.MainThread
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Clock
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * App lock timer (T-071, SPEC §12): locked on a cold start (a new process) and again after [BACKGROUND_TIMEOUT] in the
 * background. Whether the lock applies at all (`AppSettings.appLockEnabled`, completed onboarding, a screen lock on the
 * phone) is decided by [AppLockViewModel]; this class only knows "locked since the last unlock".
 *
 * Time comes from the injected [Clock]. A clock that went backwards while the app was in the background (the user or
 * the network changed the time) counts as a timeout, so changing the time never skips the lock.
 */
@Singleton
internal class AppLock
    @Inject
    constructor(
        private val clock: Clock,
    ) {
        private val lockedFlow = MutableStateFlow(true)

        /** `true` from the start of the process until [unlock], and again after a long enough background period. */
        val locked: StateFlow<Boolean> = lockedFlow.asStateFlow()

        private var backgroundSince: Instant? = null

        /** The app's UI is no longer visible (activity stopped). Repeated calls keep the first instant. */
        @MainThread
        fun onBackground() {
            if (backgroundSince == null) backgroundSince = clock.instant()
        }

        /** The app's UI is visible again: locks when it was away for [BACKGROUND_TIMEOUT] or longer. */
        @MainThread
        fun onForeground() {
            val since = backgroundSince ?: return
            backgroundSince = null
            val away = Duration.between(since, clock.instant())
            if (away.isNegative || away >= BACKGROUND_TIMEOUT) lockedFlow.value = true
        }

        /** After a successful unlock, or when the lock does not apply (turned off, onboarding, no screen lock). */
        @MainThread
        fun unlock() {
            lockedFlow.value = false
        }

        companion object {
            /** "re-lock after 5 min in background" (SPEC §12, P08 copy). */
            val BACKGROUND_TIMEOUT: Duration = Duration.ofMinutes(5)
        }
    }
