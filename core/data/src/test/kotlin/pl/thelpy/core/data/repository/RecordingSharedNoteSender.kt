package pl.thelpy.core.data.repository

/**
 * Records what [LocalNotesRepository.share] would send. Backend API 1.1.0 has no shared-note endpoint (D-096), so the
 * share logic is tested against this sender instead of HTTP; [failure] is thrown instead of sending when set.
 */
internal class RecordingSharedNoteSender : SharedNoteSender {
    val sent = mutableListOf<Pair<String, SharedNotePayload>>()
    var failure: Throwable? = null

    override suspend fun send(
        sessionId: String,
        payload: SharedNotePayload,
    ) {
        failure?.let { throw it }
        sent += sessionId to payload
    }
}
