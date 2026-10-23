package pl.thelpy.wear.moment

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.wear.protolayout.ActionBuilders.LaunchAction
import androidx.wear.protolayout.DeviceParametersBuilders
import androidx.wear.protolayout.LayoutElementBuilders.Box
import androidx.wear.protolayout.LayoutElementBuilders.Column
import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import androidx.wear.protolayout.LayoutElementBuilders.Row
import androidx.wear.protolayout.LayoutElementBuilders.Text
import androidx.wear.protolayout.ModifiersBuilders.Clickable
import androidx.wear.protolayout.ModifiersBuilders.Modifiers
import androidx.wear.protolayout.expression.VersionBuilders.VersionInfo
import androidx.wear.tiles.RequestBuilders.TileRequest
import androidx.wear.tiles.TileBuilders.Tile
import androidx.wear.tiles.testing.TestTileClient
import com.google.common.util.concurrent.ListenableFuture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import pl.thelpy.wear.MainActivity
import java.util.concurrent.Executor

/**
 * W-008 acceptance: the tile, requested through the tiles testing client (TestTileClient) as the system tile host
 * would: one large button "Oznacz moment" / "Coś się teraz dzieje" whose tap opens [MarkMomentActivity] through this
 * app's PendingIntent, or the launcher activity on a renderer without PendingIntent support.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w227dp-h227dp-small-notlong-round-watch-xhdpi-keyshidden-nonav")
internal class MarkMomentTileTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val client =
        TestTileClient(MarkMomentTileService(), Executor(Runnable::run))

    @Test
    fun oneLargeButtonWithTheLabelAndTheSubtitle() {
        val root = rootOf(requestTile(PENDING_INTENT_RENDERER))

        val clickables = root.walk().mapNotNull { element -> element.modifiers()?.clickable?.let { element to it } }
        val (button, clickable) = clickables.single()
        assertEquals(MarkMomentTile.CLICKABLE_ID, clickable.id)
        // Both texts are inside the one button, and they are the only texts of the tile: no data, no stress.
        assertEquals(listOf("Oznacz moment", "Coś się teraz dzieje"), button.texts())
        assertEquals(listOf("Oznacz moment", "Coś się teraz dzieje"), root.texts())
    }

    @Test
    fun theTapOpensTheMarkActivityThroughThisAppsPendingIntent() {
        val clickable = clickableOf(requestTile(PENDING_INTENT_RENDERER))

        val action = clickable.onClick
        assertFalse("$action", action is LaunchAction)
        assertEquals("PendingIntentAction", action?.javaClass?.simpleName)

        val intent = shadowOf(MarkMomentTile.markMomentIntent(context))
        assertTrue(intent.isActivityIntent)
        assertTrue(intent.isImmutable)
        assertEquals(MarkMomentActivity::class.java.name, intent.savedIntent.component?.className)
        assertEquals(context.packageName, intent.savedIntent.component?.packageName)
    }

    @Test
    fun anOlderRendererGetsALaunchActionToTheLauncherActivity() {
        val clickable = clickableOf(requestTile(OLD_RENDERER))

        val action = clickable.onClick
        assertTrue("$action", action is LaunchAction)
        val activity = (action as LaunchAction).androidActivity
        assertEquals(context.packageName, activity?.packageName)
        assertEquals(MainActivity::class.java.name, activity?.className)
    }

    @Test
    fun resourcesMatchTheTileVersion() {
        val tile = requestTile(PENDING_INTENT_RENDERER)
        val resources =
            client
                .requestTileResourcesAsync(
                    androidx.wear.tiles.RequestBuilders.ResourcesRequest
                        .Builder()
                        .setVersion(tile.resourcesVersion)
                        .build(),
                ).await()

        assertTrue(tile.resourcesVersion.startsWith(MarkMomentTile.RESOURCES_VERSION))
        assertTrue(resources.idToImageMapping.isEmpty())
    }

    private fun requestTile(renderer: VersionInfo): Tile =
        client
            .requestTile(
                TileRequest
                    .Builder()
                    .setDeviceConfiguration(
                        DeviceParametersBuilders.DeviceParameters
                            .Builder()
                            .setScreenWidthDp(SCREEN_DP)
                            .setScreenHeightDp(SCREEN_DP)
                            .setScreenDensity(SCREEN_DENSITY)
                            .setFontScale(1f)
                            .setScreenShape(DeviceParametersBuilders.SCREEN_SHAPE_ROUND)
                            .setDevicePlatform(DeviceParametersBuilders.DEVICE_PLATFORM_WEAR_OS)
                            .setRendererSchemaVersion(renderer)
                            .build(),
                    ).build(),
            ).await()

    /** The client answers on the main looper (paused under Robolectric): run it, then read the result. */
    private fun <T> ListenableFuture<T>.await(): T {
        shadowOf(Looper.getMainLooper()).idle()
        return get()
    }

    private fun rootOf(tile: Tile): LayoutElement {
        val entry = checkNotNull(tile.tileTimeline).timelineEntries.single()
        return checkNotNull(checkNotNull(entry.layout).root)
    }

    private fun clickableOf(tile: Tile): Clickable =
        rootOf(tile).walk().mapNotNull { it.modifiers()?.clickable }.single()

    private fun LayoutElement.walk(): List<LayoutElement> {
        val children =
            when (this) {
                is Box -> contents
                is Column -> contents
                is Row -> contents
                else -> emptyList()
            }
        return listOf(this) + children.flatMap { it.walk() }
    }

    private fun LayoutElement.modifiers(): Modifiers? =
        when (this) {
            is Box -> modifiers
            is Column -> modifiers
            is Row -> modifiers
            is Text -> modifiers
            else -> null
        }

    private fun LayoutElement.texts(): List<String> = walk().filterIsInstance<Text>().mapNotNull { it.text?.value }

    private companion object {
        const val SCREEN_DP = 227
        const val SCREEN_DENSITY = 2f

        /** A current Wear OS 6 tile renderer (PendingIntent clicks are schema 1.526+). */
        val PENDING_INTENT_RENDERER: VersionInfo =
            VersionInfo
                .Builder()
                .setMajor(1)
                .setMinor(600)
                .build()

        /** A Wear OS 4 era renderer. */
        val OLD_RENDERER: VersionInfo =
            VersionInfo
                .Builder()
                .setMajor(1)
                .setMinor(300)
                .build()
    }
}
