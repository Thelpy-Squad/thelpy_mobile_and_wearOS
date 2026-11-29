package pl.thelpy.app.debug.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import pl.thelpy.app.R
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/**
 * Debug builds only (T-065, declared in `src/debug/AndroidManifest.xml` with its own launcher entry
 * "Thelpy · eksport CSV"): user-initiated export of the sensor windows and the raw watch samples (D-090) to the share
 * sheet for the algorithm team.
 * The release variant has no such activity, provider or class (`ReleaseHasNoDebugExportTest`).
 */
@AndroidEntryPoint
internal class SensorCsvExportActivity : ComponentActivity() {
    private val viewModel: SensorCsvExportViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.shareRequests.collect { share(it.export) }
            }
        }
        setContent {
            ThelpyTheme {
                val state by viewModel.state.collectAsStateWithLifecycle()
                SensorCsvExportScreen(state = state, onEvent = viewModel::onEvent, onBack = ::finish)
            }
        }
    }

    /** All files of the export at once: windows and raw samples (D-090), or the one arousal test zip. */
    private fun share(export: SensorCsvExport) {
        val uris = ArrayList(export.files.map(ExportFile::uri))
        val send =
            if (uris.size == 1) {
                Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.single())
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            }
        send
            .setType(export.mimeType)
            .putExtra(Intent.EXTRA_SUBJECT, export.files.first().fileName)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // The chooser and its target only get the read grant through ClipData.
        val clip = ClipData.newRawUri(export.files.first().fileName, uris.first())
        uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
        send.clipData = clip
        startActivity(Intent.createChooser(send, getString(R.string.debug_export_share_title)))
    }

    companion object {
        const val CSV_MIME_TYPE: String = "text/csv"

        /** The arousal test export: one zip (`thelpy-arousal-<stamp>.zip`). */
        const val ZIP_MIME_TYPE: String = "application/zip"

        /** For a future row in the debug menu. */
        fun intent(context: Context): Intent = Intent(context, SensorCsvExportActivity::class.java)
    }
}
