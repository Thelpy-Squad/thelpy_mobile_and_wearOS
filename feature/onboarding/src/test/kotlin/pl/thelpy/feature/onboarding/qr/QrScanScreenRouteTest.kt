package pl.thelpy.feature.onboarding.qr

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/** T-080: P04 camera permission flow and code hand-over, with a fake camera and a fake permission dialog. */
@RunWith(AndroidJUnit4::class)
internal class QrScanScreenRouteTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val camera = FakeQrCamera()
    private val dialog = FakePermissionDialog()
    private val scannedCodes = mutableListOf<String>()
    private var manualClicks = 0

    private fun grantCamera() = shadowOf(composeRule.activity.application).grantPermissions(CAMERA_PERMISSION)

    private fun showRoute() {
        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides dialog) {
                ThelpyTheme {
                    QrScanScreenRoute(
                        onBack = {},
                        onEnterCode = { manualClicks++ },
                        onCodeScan = { scannedCodes += it },
                        camera = camera,
                    )
                }
            }
        }
    }

    @Test
    fun grantedPermissionShowsCameraWithoutAsking() {
        grantCamera()

        showRoute()

        composeRule.onNodeWithTag(FAKE_PREVIEW_TAG).assertExists()
        composeRule.onNodeWithText("Skieruj aparat na kod QR od terapeuty.").assertIsDisplayed()
        assertEquals(0, dialog.launches)
    }

    @Test
    fun firstCodeIsReportedOnce() {
        grantCamera()
        showRoute()

        composeRule.runOnIdle {
            camera.emit("K7M4QX")
            camera.emit("ABC123")
        }

        composeRule.runOnIdle { assertEquals(listOf("K7M4QX"), scannedCodes) }
    }

    @Test
    fun permissionIsAskedAndGrantShowsCamera() {
        dialog.grant = { grantCamera() }

        showRoute()

        composeRule.onNodeWithTag(FAKE_PREVIEW_TAG).assertExists()
        assertEquals(1, dialog.launches)
    }

    @Test
    fun refusalShowsCalmDeniedStateWithManualPathAndSettings() {
        showRoute()

        composeRule.onNodeWithText("Bez dostępu do aparatu").assertIsDisplayed()
        composeRule.onNodeWithTag(FAKE_PREVIEW_TAG).assertDoesNotExist()
        assertEquals(1, dialog.launches)

        composeRule.onNodeWithText("Wpisz kod ręcznie").performClick()
        assertEquals(1, manualClicks)

        composeRule.onNodeWithText("Otwórz ustawienia").performScrollTo().performClick()
        val settings = requireNotNull(shadowOf(composeRule.activity).nextStartedActivity) { "no settings opened" }
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, settings.action)
        assertEquals("package:${composeRule.activity.packageName}", settings.dataString)
    }

    @Test
    fun permissionGrantedInSettingsShowsCameraOnReturn() {
        showRoute()
        composeRule.onNodeWithText("Bez dostępu do aparatu").assertIsDisplayed()

        grantCamera()
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)

        composeRule.onNodeWithTag(FAKE_PREVIEW_TAG).assertExists()
        composeRule.onNodeWithText("Bez dostępu do aparatu").assertDoesNotExist()
        // Coming back does not ask again.
        assertEquals(1, dialog.launches)
    }

    /** Stands in for CameraX: a tagged box; [emit] plays a code read from a frame. */
    private class FakeQrCamera : QrCamera {
        private var onCode: (String) -> Unit = {}

        fun emit(code: String) = onCode(code)

        @Composable
        override fun Preview(
            onCodeScan: (String) -> Unit,
            modifier: Modifier,
        ) {
            SideEffect { onCode = onCodeScan }
            Box(modifier.testTag(FAKE_PREVIEW_TAG))
        }
    }

    /** Answers the permission request at once: [grant] runs before a positive answer, `null` refuses. */
    private class FakePermissionDialog : ActivityResultRegistryOwner {
        var grant: (() -> Unit)? = null
        var launches = 0

        override val activityResultRegistry: ActivityResultRegistry =
            object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int,
                    contract: ActivityResultContract<I, O>,
                    input: I,
                    options: ActivityOptionsCompat?,
                ) {
                    launches++
                    val granted = grant
                    granted?.invoke()
                    dispatchResult(requestCode, granted != null)
                }
            }
    }

    private companion object {
        const val FAKE_PREVIEW_TAG = "fake-camera-preview"
    }
}
