package pl.thelpy.app.debug.export

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

internal sealed interface SensorCsvExportUiState {
    /** Nothing exported yet in this session. */
    data object Idle : SensorCsvExportUiState

    /** The consent dialog is shown; nothing is written before it is confirmed. */
    data object Consent : SensorCsvExportUiState

    data object Exporting : SensorCsvExportUiState

    /** The share sheet was opened for files with [rows] windows and [beats] raw beat intervals. */
    data class Exported(
        val rows: Int,
        val beats: Int = 0,
    ) : SensorCsvExportUiState

    /** No window stored yet. */
    data object Empty : SensorCsvExportUiState

    data object Error : SensorCsvExportUiState
}

internal sealed interface SensorCsvExportEvent {
    data object ExportClicked : SensorCsvExportEvent

    data object ConsentConfirmed : SensorCsvExportEvent

    data object ConsentDismissed : SensorCsvExportEvent
}

/** One-off: open the share sheet for the written file. */
internal data class ShareCsv(
    val export: SensorCsvExport,
)

/** Debug builds only (T-065): export after an explicit consent, then hand the file to the share sheet. */
@HiltViewModel
internal class SensorCsvExportViewModel
    @Inject
    constructor(
        private val exporter: SensorCsvExporter,
    ) : ViewModel() {
        private val mutableState = MutableStateFlow<SensorCsvExportUiState>(SensorCsvExportUiState.Idle)
        val state: StateFlow<SensorCsvExportUiState> = mutableState.asStateFlow()

        private val shareChannel = Channel<ShareCsv>(Channel.BUFFERED)
        val shareRequests: Flow<ShareCsv> = shareChannel.receiveAsFlow()

        fun onEvent(event: SensorCsvExportEvent) {
            when (event) {
                SensorCsvExportEvent.ExportClicked -> {
                    if (mutableState.value != SensorCsvExportUiState.Exporting) {
                        mutableState.value = SensorCsvExportUiState.Consent
                    }
                }

                SensorCsvExportEvent.ConsentDismissed -> {
                    mutableState.value = SensorCsvExportUiState.Idle
                }

                SensorCsvExportEvent.ConsentConfirmed -> {
                    export()
                }
            }
        }

        private fun export() {
            if (mutableState.value != SensorCsvExportUiState.Consent) return
            mutableState.value = SensorCsvExportUiState.Exporting
            viewModelScope.launch {
                val result = runCatching { exporter.export() }
                result.exceptionOrNull()?.let { if (it is CancellationException) throw it }
                val export = result.getOrNull()
                mutableState.value =
                    when {
                        result.isFailure -> {
                            SensorCsvExportUiState.Error
                        }

                        export == null -> {
                            SensorCsvExportUiState.Empty
                        }

                        else -> {
                            shareChannel.send(ShareCsv(export))
                            SensorCsvExportUiState.Exported(export.rows, export.ibiRows)
                        }
                    }
            }
        }
    }
