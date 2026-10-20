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
 * "Thelpy · eksport CSV"): user-initiated export of the sensor windows to the share sheet for the algorithm team.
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

    private fun share(export: SensorCsvExport) {
        val send =
            Intent(Intent.ACTION_SEND)
                .setType(CSV_MIME_TYPE)
                .putExtra(Intent.EXTRA_STREAM, export.uri)
                .putExtra(Intent.EXTRA_SUBJECT, export.fileName)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // The chooser and its target only get the read grant through ClipData.
        send.clipData = ClipData.newRawUri(export.fileName, export.uri)
        startActivity(Intent.createChooser(send, getString(R.string.debug_export_share_title)))
    }

    companion object {
        const val CSV_MIME_TYPE: String = "text/csv"

        /** For a future row in the debug menu. */
        fun intent(context: Context): Intent = Intent(context, SensorCsvExportActivity::class.java)
    }
}
