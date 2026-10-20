package pl.thelpy.core.data.sync

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import pl.thelpy.core.common.AppError
import pl.thelpy.core.common.IoDispatcher
import pl.thelpy.core.data.repository.SharedNotePayload
import pl.thelpy.core.data.repository.SharedNoteSender
import pl.thelpy.core.model.NoteItemKind
import pl.thelpy.core.network.error.requireSuccess
import pl.thelpy.core.network.generated.api.NotesApi
import pl.thelpy.core.network.generated.model.SharedNoteItem
import pl.thelpy.core.network.generated.model.SharedNoteItemKind
import pl.thelpy.core.network.generated.model.SharedNoteRequest
import pl.thelpy.core.network.generated.model.SharedNoteSection
import javax.inject.Inject

/** `PUT /patient/sessions/{sessionId}/shared-note`: sections (key, title, text) and item labels only. */
internal class RemoteSharedNoteSender
    @Inject
    constructor(
        private val notesApi: NotesApi,
        @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : SharedNoteSender {
        override suspend fun send(
            sessionId: String,
            payload: SharedNotePayload,
        ) {
            val session = uuidOrNull(sessionId) ?: throw AppError.Unknown(IllegalArgumentException("session id"))
            val cycle = uuidOrNull(payload.cycleId) ?: throw AppError.Unknown(IllegalArgumentException("cycle id"))
            val request =
                SharedNoteRequest(
                    cycleId = cycle,
                    sections =
                        payload.sections.map {
                            SharedNoteSection(
                                key = it.key,
                                title = it.title,
                                text = it.text,
                            )
                        },
                    items =
                        payload.items.map {
                            val kind =
                                when (it.kind) {
                                    NoteItemKind.MOMENT -> SharedNoteItemKind.MOMENT
                                    NoteItemKind.FEELING -> SharedNoteItemKind.FEELING
                                }
                            SharedNoteItem(kind = kind, label = it.label)
                        },
                )
            withContext(ioDispatcher) { notesApi.putSharedNote(session, request).requireSuccess() }
        }
    }
