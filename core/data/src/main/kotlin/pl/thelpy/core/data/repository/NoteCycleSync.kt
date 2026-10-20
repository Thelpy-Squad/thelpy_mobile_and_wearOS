package pl.thelpy.core.data.repository

import kotlinx.coroutines.flow.first
import pl.thelpy.core.common.SessionCalendar
import pl.thelpy.core.model.NoteCycle
import pl.thelpy.core.model.Session
import javax.inject.Inject

/**
 * Keeps the notes cycle in line with the session calendar (D-016: a cycle is [previous session start, next session
 * start)). Runs on open (P24, "Weź na sesję"); no worker is needed because nothing happens to a note between opens.
 */
public class NoteCycleSync
    @Inject
    constructor(
        private val configRepository: ConfigRepository,
        private val notesRepository: NotesRepository,
        private val calendar: SessionCalendar,
    ) {
        /** [sync] with the sessions of the cached config (none before the first refresh). */
        public suspend fun syncNow(): NoteCycle =
            sync(
                configRepository.config
                    .first()
                    ?.sessions
                    .orEmpty(),
            )

        /** Returns the active cycle, creating one for the next session if there is none. */
        public suspend fun sync(sessions: List<Session>): NoteCycle {
            val cycle = calendar.cycleAt(sessions)
            return notesRepository.ensureActiveCycle(cycle.nextSession?.id)
        }
    }
