package pl.thelpy.core.data.repository

import androidx.room.withTransaction
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import pl.thelpy.core.common.AppError
import pl.thelpy.core.common.appResultOf
import pl.thelpy.core.data.mapper.toEntity
import pl.thelpy.core.data.mapper.toModel
import pl.thelpy.core.database.ThelpyDatabase
import pl.thelpy.core.database.dao.NoteContentDao
import pl.thelpy.core.database.dao.NoteCycleDao
import pl.thelpy.core.database.model.NoteCycleEntity
import pl.thelpy.core.database.model.NoteItemEntity
import pl.thelpy.core.database.model.NoteSectionEntity
import pl.thelpy.core.model.Note
import pl.thelpy.core.model.NoteCycle
import pl.thelpy.core.model.NoteItem
import pl.thelpy.core.model.NoteSectionText
import pl.thelpy.core.model.NoteShareMode
import java.time.Clock
import java.util.UUID
import javax.inject.Inject

/**
 * Exactly what `PUT /patient/sessions/{sessionId}/shared-note` sends (P27 preview uses the same builder): the
 * sections the patient wrote (non-blank) and the "Weź na sesję" item labels. Nothing else of the note is sent.
 */
public data class SharedNotePayload(
    val cycleId: String,
    val sections: List<NoteSectionText>,
    val items: List<NoteItem>,
)

/**
 * Private notes per cycle. Local only, with one explicit exception: [share] on session day, started by the patient
 * (SPEC §7.1). Sending goes through a single narrow interface, so the local part has no network dependency (tested).
 */
@Suppress("TooManyFunctions") // One operation per note action (P24–P27, TakeToSession, NoteCycleSync).
public interface NotesRepository {
    /**
     * Whether the note can be sent to the therapist on session day ([share]). `false` while the backend has no
     * shared-note endpoint (API 1.1.0, D-096): session day then offers only "at session" and "private".
     */
    public val sharingAvailable: Boolean

    /** The active cycle with its content, `null` before the first cycle exists. */
    public val activeNote: Flow<Note?>

    /** Archived cycles (P26), most recently archived first. */
    public val archivedCycles: Flow<List<NoteCycle>>

    public fun observeNote(cycleId: String): Flow<Note?>

    /** Returns the active cycle, creating one for [sessionId] if there is none. */
    public suspend fun ensureActiveCycle(sessionId: String?): NoteCycle

    /** Archives the active cycle (now read-only) and starts a new one for [sessionId] (T-052). */
    public suspend fun startNewCycle(sessionId: String?): NoteCycle

    /**
     * Points the active cycle [cycleId] at [sessionId] when the next session changed (cancelled, moved or added) and
     * resets its session-day choice to [NoteShareMode.NONE]: a choice belongs to the session it was made for (T-054).
     * Content stays. Archived cycles are never changed.
     */
    public suspend fun retarget(
        cycleId: String,
        sessionId: String?,
    )

    /** Autosave of one section of the active cycle (creates the cycle if needed). */
    public suspend fun saveSection(
        key: String,
        title: String,
        text: String,
    )

    /** Adds a "Weź na sesję" item to the active cycle: a moment ([momentId]) or a feeling key ([feeling]). */
    public suspend fun addItem(
        momentId: String?,
        feeling: String?,
        label: String,
    ): NoteItem

    public suspend fun removeItem(itemId: String)

    /** Removes the items of a moment (toggle turned off). */
    public suspend fun removeItemsForMoment(momentId: String)

    /** P25 choice without sending anything ([NoteShareMode.AT_SESSION], [NoteShareMode.PRIVATE]). */
    public suspend fun setShareMode(
        cycleId: String,
        mode: NoteShareMode,
    )

    /** What [share] would send for [cycleId] (P27). */
    public suspend fun buildSharePayload(cycleId: String): SharedNotePayload

    /**
     * Sends [buildSharePayload] for the session [sessionId] and marks the cycle [NoteShareMode.SHARED]. Fails with
     * [AppError.NotSessionDay] (`409`) outside session day, [AppError.Network] when offline.
     */
    public suspend fun share(
        cycleId: String,
        sessionId: String,
    ): Result<Unit>
}

/** The single outbound path of notes (implemented over `NotesApi`). */
internal fun interface SharedNoteSender {
    suspend fun send(
        sessionId: String,
        payload: SharedNotePayload,
    )
}

@Suppress("TooManyFunctions") // Mirrors NotesRepository.
internal class LocalNotesRepository
    @Inject
    constructor(
        private val database: ThelpyDatabase,
        private val cycleDao: NoteCycleDao,
        private val contentDao: NoteContentDao,
        private val sender: SharedNoteSender,
        private val clock: Clock,
    ) : NotesRepository {
        // No shared-note endpoint in backend API 1.1.0 (D-096, B-014); flip with the sender when it returns.
        override val sharingAvailable: Boolean = false

        @OptIn(ExperimentalCoroutinesApi::class)
        override val activeNote: Flow<Note?> =
            cycleDao
                .observeActive()
                .flatMapLatest { cycle -> cycle?.let { observeNote(it.id) } ?: flowOf(null) }
                .distinctUntilChanged()

        override val archivedCycles: Flow<List<NoteCycle>> =
            cycleDao.observeArchived().map { list -> list.map { it.toModel() } }.distinctUntilChanged()

        override fun observeNote(cycleId: String): Flow<Note?> =
            combine(
                cycleDao.observe(cycleId),
                contentDao.observeSections(cycleId),
                contentDao.observeItems(cycleId),
            ) { cycle, sections, items ->
                cycle?.let { Note(it.toModel(), sections.map { s -> s.toModel() }, items.map { i -> i.toModel() }) }
            }.distinctUntilChanged()

        override suspend fun ensureActiveCycle(sessionId: String?): NoteCycle =
            database
                .withTransaction {
                    cycleDao.getActive() ?: newCycle(sessionId).also { cycleDao.insert(it) }
                }.toModel()

        override suspend fun startNewCycle(sessionId: String?): NoteCycle {
            val cycle = newCycle(sessionId)
            cycleDao.startNewCycle(cycle, archivedAt = clock.instant())
            return cycle.toModel()
        }

        override suspend fun retarget(
            cycleId: String,
            sessionId: String?,
        ) {
            cycleDao.retarget(cycleId, sessionId)
        }

        private fun newCycle(sessionId: String?): NoteCycleEntity =
            NoteCycleEntity(id = UUID.randomUUID().toString(), sessionId = sessionId, startedAt = clock.instant())

        override suspend fun saveSection(
            key: String,
            title: String,
            text: String,
        ) {
            val cycle = ensureActiveCycle(sessionId = null)
            val section =
                NoteSectionEntity(cycle.id, sectionKey = key, title = title, text = text, updatedAt = clock.instant())
            contentDao.upsertSection(section)
        }

        override suspend fun addItem(
            momentId: String?,
            feeling: String?,
            label: String,
        ): NoteItem {
            val cycle = ensureActiveCycle(sessionId = null)
            val item =
                NoteItemEntity(
                    id = UUID.randomUUID().toString(),
                    cycleId = cycle.id,
                    momentId = momentId,
                    feeling = feeling,
                    label = label,
                    addedAt = clock.instant(),
                )
            contentDao.insertItem(item)
            return item.toModel()
        }

        override suspend fun removeItem(itemId: String) {
            contentDao.deleteItem(itemId)
        }

        override suspend fun removeItemsForMoment(momentId: String) {
            contentDao.deleteItemsForMoment(momentId)
        }

        override suspend fun setShareMode(
            cycleId: String,
            mode: NoteShareMode,
        ) {
            val sharedAt = if (mode == NoteShareMode.SHARED) clock.instant() else null
            cycleDao.updateShareMode(cycleId, mode.toEntity(), sharedAt)
        }

        override suspend fun buildSharePayload(cycleId: String): SharedNotePayload =
            SharedNotePayload(
                cycleId = cycleId,
                sections = contentDao.sections(cycleId).map { it.toModel() }.filter { it.text.isNotBlank() },
                items = contentDao.items(cycleId).map { it.toModel() },
            )

        override suspend fun share(
            cycleId: String,
            sessionId: String,
        ): Result<Unit> =
            appResultOf {
                sender.send(sessionId, buildSharePayload(cycleId))
                setShareMode(cycleId, NoteShareMode.SHARED)
            }
    }
