package pl.thelpy.core.data.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import pl.thelpy.core.model.NoteItem
import javax.inject.Inject

/**
 * "Weź na sesję" (T-051): moments (P16/P18) and the day's feelings (P13) become items of the active note cycle, shown
 * in "O czym chcę porozmawiać". Only the active cycle changes; archived cycles stay read-only. Item labels are given
 * by the caller and are all a shared note would carry, so callers pass no times or descriptions.
 */
public class TakeToSession
    @Inject
    constructor(
        private val notesRepository: NotesRepository,
        private val noteCycleSync: NoteCycleSync,
    ) {
        /** Feeling keys that have an item in the active cycle. */
        public val feelingsInActiveNote: Flow<Set<String>> =
            notesRepository.activeNote
                .map { note ->
                    note
                        ?.items
                        .orEmpty()
                        .mapNotNull { it.feeling }
                        .toSet()
                }.distinctUntilChanged()

        /** Adds the moment unless the active cycle already has it. */
        public suspend fun addMoment(
            momentId: String,
            label: String,
        ) {
            if (activeItems().none { it.momentId == momentId }) {
                notesRepository.addItem(momentId = momentId, feeling = null, label = label)
            }
        }

        public suspend fun removeMoment(momentId: String) {
            activeItems().filter { it.momentId == momentId }.forEach { notesRepository.removeItem(it.id) }
        }

        /** Adds the feelings ([labels] by key) that the active cycle does not have yet. */
        public suspend fun addFeelings(labels: Map<String, String>) {
            val present = activeItems().mapNotNull { it.feeling }.toSet()
            labels
                .filterKeys { it !in present }
                .forEach { (key, label) -> notesRepository.addItem(momentId = null, feeling = key, label = label) }
        }

        public suspend fun removeFeelings(keys: Set<String>) {
            activeItems().filter { it.feeling in keys }.forEach { notesRepository.removeItem(it.id) }
        }

        /** Items of the active cycle, after making sure the cycle matches the session calendar. */
        private suspend fun activeItems(): List<NoteItem> {
            val cycle = noteCycleSync.syncNow()
            return notesRepository
                .observeNote(cycle.id)
                .first()
                ?.items
                .orEmpty()
        }
    }
