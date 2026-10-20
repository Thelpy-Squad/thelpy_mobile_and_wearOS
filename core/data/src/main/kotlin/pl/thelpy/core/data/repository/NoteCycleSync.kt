package pl.thelpy.core.data.repository

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pl.thelpy.core.common.SessionCalendar
import pl.thelpy.core.model.NoteCycle
import pl.thelpy.core.model.Session
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps the notes cycle in line with the session calendar (D-016: a cycle is [previous session start, next session
 * start)). Runs on open (P24, P25, "Weź na sesję"); no worker is needed because nothing happens to a note between
 * opens, so the archive happens on the first open after the session started. Calls are serialised, so two screens
 * opening at once never start two cycles.
 */
@Singleton
public class NoteCycleSync
    @Inject
    constructor(
        private val configRepository: ConfigRepository,
        private val notesRepository: NotesRepository,
        private val calendar: SessionCalendar,
    ) {
        private val mutex = Mutex()

        /** [sync] with the sessions of the cached config (none before the first refresh). */
        public suspend fun syncNow(): NoteCycle =
            sync(
                configRepository.config
                    .first()
                    ?.sessions
                    .orEmpty(),
            )

        /**
         * Returns the active cycle, creating one for the next session if there is none. When a session has started
         * since the active cycle began (T-052: "at session start time"), that cycle is archived (read-only from then
         * on) and a new one starts for the next session.
         */
        public suspend fun sync(sessions: List<Session>): NoteCycle =
            mutex.withLock {
                val cycle = calendar.cycleAt(sessions)
                val active = notesRepository.ensureActiveCycle(cycle.nextSession?.id)
                val currentStart = cycle.start
                if (currentStart != null && active.startedAt.isBefore(currentStart)) {
                    notesRepository.startNewCycle(cycle.nextSession?.id)
                } else {
                    active
                }
            }
    }
