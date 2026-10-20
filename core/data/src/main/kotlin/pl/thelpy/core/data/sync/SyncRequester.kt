package pl.thelpy.core.data.sync

import pl.thelpy.core.common.AppError

/** Asks for the outbox to be uploaded soon (SPEC §11: `SyncWorker` after any outbox write; `WorkManagerScheduler`). */
internal fun interface SyncRequester {
    fun requestSync()
}

/**
 * A failure that retrying cannot fix (the server rejected the row itself, e.g. `404 TASK_NOT_FOUND` for a task the
 * therapist deleted, `422 INVALID_WEEK`): the outbox row is dropped (marked synced) instead of being retried
 * forever. Unauthorized, timeouts, `429` and `5xx` are retryable.
 */
internal fun Throwable.isPermanentUploadFailure(): Boolean {
    val status = (this as? AppError.Server)?.status ?: return false
    return status in PERMANENT_STATUS && status !in RETRYABLE_CLIENT_STATUS
}

private val PERMANENT_STATUS = 400..499
private val RETRYABLE_CLIENT_STATUS = setOf(401, 403, 408, 429)
