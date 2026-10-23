package pl.thelpy.feature.settings

import android.content.Context
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.testing.captureAllVariants
import pl.thelpy.feature.settings.datasent.DataSentPreviewData
import pl.thelpy.feature.settings.datasent.DataSentScreen
import pl.thelpy.feature.settings.datasent.DataSentUiState
import pl.thelpy.feature.settings.delete.DeleteDataPreviewData
import pl.thelpy.feature.settings.delete.DeleteDataScreen
import pl.thelpy.feature.settings.delete.DeleteDataUiState
import pl.thelpy.feature.settings.profile.ProfileActions
import pl.thelpy.feature.settings.profile.ProfilePreviewData
import pl.thelpy.feature.settings.profile.ProfileScreen
import pl.thelpy.feature.settings.profile.ProfileUiState

/**
 * Roborazzi baselines for SPEC §5.2: P29 (default, plus blocked notifications / no watch / no screen lock, plus P32
 * therapy ended), P30 (default with and without sent history) and P31 (default, deleting, server unreachable).
 */
@RunWith(AndroidJUnit4::class)
class SettingsScreenshotTest {
    /** The deleting state shows a loading button; Roborazzi never settles on an infinite spinner (D-022). */
    @Before
    fun disableAnimations() {
        Settings.Global.putFloat(
            ApplicationProvider.getApplicationContext<Context>().contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
    }

    @Test
    fun p29_profile_default() = profile("p29_profile_default", ProfilePreviewData.default)

    @Test
    fun p29_profile_attention() = profile("p29_profile_attention", ProfilePreviewData.attention)

    @Test
    fun p29_profile_therapy_ended() = profile("p29_profile_therapy_ended", ProfilePreviewData.therapyEnded)

    @Test
    fun p29_profile_watch_stale() = profile("p29_profile_watch_stale", ProfilePreviewData.watchStale)

    @Test
    fun p30_data_sent_default() = dataSent("p30_data_sent_default", DataSentPreviewData.nothingSent)

    @Test
    fun p30_data_sent_history() = dataSent("p30_data_sent_history", DataSentPreviewData.withHistory)

    @Test
    fun p31_delete_default() = delete("p31_delete_default", DeleteDataPreviewData.default)

    @Test
    fun p31_delete_deleting() = delete("p31_delete_deleting", DeleteDataPreviewData.deleting)

    @Test
    fun p31_delete_server_failed() = delete("p31_delete_server_failed", DeleteDataPreviewData.serverFailed)

    private fun profile(
        name: String,
        state: ProfileUiState,
    ) = captureAllVariants(name) {
        ThelpyTheme { ProfileScreen(state = state, onEvent = {}, actions = ProfileActions()) }
    }

    private fun dataSent(
        name: String,
        state: DataSentUiState,
    ) = captureAllVariants(name) {
        ThelpyTheme { DataSentScreen(state = state, onBack = {}, onOpenHelp = {}) }
    }

    private fun delete(
        name: String,
        state: DeleteDataUiState,
    ) = captureAllVariants(name) {
        ThelpyTheme { DeleteDataScreen(state = state, onEvent = {}, onBack = {}, onOpenHelp = {}) }
    }
}
