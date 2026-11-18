package pl.thelpy.core.testing.fakes.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import pl.thelpy.core.common.AppError
import pl.thelpy.core.data.repository.NotesRepository
import pl.thelpy.core.data.repository.SharedNotePayload
import pl.thelpy.core.model.Note
import pl.thelpy.core.model.NoteCycle
import pl.thelpy.core.model.NoteItem
import pl.thelpy.core.model.NoteSectionText
import pl.thelpy.core.model.NoteShareMode
import pl.thelpy.core.testing.fakes.CallRecorder
import java.time.Clock
import java.util.UUID

/** In-memory [NotesRepository]; [share] records the payload in [shared] or fails with [shareFailure]. */
@Suppress("TooManyFunctions") // Mirrors NotesRepository.
public class FakeNotesRepository(
    private val clock: Clock,
) : NotesRepository {
    public val notesFlow: MutableStateFlow<List<Note>> = MutableStateFlow(emptyList())
    public var shareFailure: AppError? = null
    override var sharingAvailable: Boolean = true
    public val shared: CallRecorder<Pair<String, SharedNotePayload>> = CallRecorder()

    override val activeNote: Flow<Note?> = notesFlow.map { notes -> notes.lastOrNull { it.cycle.isActive } }

    override val archivedCycles: Flow<List<NoteCycle>> =
        notesFlow.map { notes ->
            notes.map { it.cycle }.filter { !it.isActive }.sortedByDescending { it.archivedAt }
        }

    override fun observeNote(cycleId: String): Flow<Note?> =
        notesFlow.map { notes -> notes.firstOrNull { it.cycle.id == cycleId } }

    override suspend fun ensureActiveCycle(sessionId: String?): NoteCycle =
        notesFlow.value.lastOrNull { it.cycle.isActive }?.cycle ?: newCycle(sessionId)

    override suspend fun startNewCycle(sessionId: String?): NoteCycle {
        val now = clock.instant()
        notesFlow.update { notes ->
            notes.map { if (it.cycle.isActive) it.copy(cycle = it.cycle.copy(archivedAt = now)) else it }
        }
        return newCycle(sessionId)
    }

    override suspend fun retarget(
        cycleId: String,
        sessionId: String?,
    ) {
        updateNote(cycleId) { note ->
            if (note.cycle.isActive) {
                note.copy(
                    cycle = note.cycle.copy(sessionId = sessionId, shareMode = NoteShareMode.NONE, sharedAt = null),
                )
            } else {
                note
            }
        }
    }

    private fun newCycle(sessionId: String?): NoteCycle {
        val cycle = NoteCycle(UUID.randomUUID().toString(), sessionId, clock.instant(), null, NoteShareMode.NONE, null)
        notesFlow.update { it + Note(cycle, emptyList(), emptyList()) }
        return cycle
    }

    override suspend fun saveSection(
        key: String,
        title: String,
        text: String,
    ) {
        val cycle = ensureActiveCycle(sessionId = null)
        val section = NoteSectionText(key, title, text, clock.instant())
        updateNote(cycle.id) { note -> note.copy(sections = note.sections.filterNot { it.key == key } + section) }
    }

    override suspend fun addItem(
        momentId: String?,
        feeling: String?,
        label: String,
    ): NoteItem {
        val cycle = ensureActiveCycle(sessionId = null)
        val item = NoteItem(UUID.randomUUID().toString(), momentId, feeling, label, clock.instant())
        updateNote(cycle.id) { it.copy(items = it.items + item) }
        return item
    }

    override suspend fun removeItem(itemId: String) {
        notesFlow.update { notes -> notes.map { note -> note.copy(items = note.items.filterNot { it.id == itemId }) } }
    }

    override suspend fun removeItemsForMoment(momentId: String) {
        notesFlow.update { notes ->
            notes.map { note -> note.copy(items = note.items.filterNot { it.momentId == momentId }) }
        }
    }

    override suspend fun setShareMode(
        cycleId: String,
        mode: NoteShareMode,
    ) {
        val sharedAt = if (mode == NoteShareMode.SHARED) clock.instant() else null
        updateNote(cycleId) { it.copy(cycle = it.cycle.copy(shareMode = mode, sharedAt = sharedAt)) }
    }

    override suspend fun buildSharePayload(cycleId: String): SharedNotePayload {
        val note = notesFlow.value.firstOrNull { it.cycle.id == cycleId }
        return SharedNotePayload(
            cycleId = cycleId,
            sections =
                note
                    ?.sections
                    .orEmpty()
                    .filter { it.text.isNotBlank() }
                    .sortedBy { it.key },
            items = note?.items.orEmpty(),
        )
    }

    override suspend fun share(
        cycleId: String,
        sessionId: String,
    ): Result<Unit> {
        shareFailure?.let { return Result.failure(it) }
        shared.record(sessionId to buildSharePayload(cycleId))
        setShareMode(cycleId, NoteShareMode.SHARED)
        return Result.success(Unit)
    }

    private fun updateNote(
        cycleId: String,
        transform: (Note) -> Note,
    ) {
        notesFlow.update { notes -> notes.map { if (it.cycle.id == cycleId) transform(it) else it } }
    }
}
