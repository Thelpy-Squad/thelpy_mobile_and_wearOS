package pl.thelpy.core.data.sync

import pl.thelpy.core.common.AppError
import pl.thelpy.core.data.repository.SharedNotePayload
import pl.thelpy.core.data.repository.SharedNoteSender
import javax.inject.Inject

/**
 * Backend API 1.1.0 has no endpoint for a note shared on session day (D-096, BLOCKERS B-014), so nothing is sent and
 * the notes screen does not offer sharing (`NotesRepository.sharingAvailable` is `false`). Kept as the single outbound
 * path of notes for when the endpoint returns.
 */
internal class UnavailableSharedNoteSender
    @Inject
    constructor() : SharedNoteSender {
        override suspend fun send(
            sessionId: String,
            payload: SharedNotePayload,
        ): Unit = throw AppError.Unknown(UnsupportedOperationException("No shared-note endpoint in backend API 1.1.0"))
    }
