package pl.thelpy.wear.moment

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.DeviceParametersBuilders.DeviceParameters
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import androidx.wear.protolayout.ModifiersBuilders.Clickable
import androidx.wear.protolayout.ProtoLayoutScope
import androidx.wear.protolayout.TimelineBuilders.Timeline
import androidx.wear.protolayout.material3.ButtonDefaults.filledTonalButtonColors
import androidx.wear.protolayout.material3.ColorScheme
import androidx.wear.protolayout.material3.button
import androidx.wear.protolayout.material3.materialScope
import androidx.wear.protolayout.material3.primaryLayout
import androidx.wear.protolayout.material3.text
import androidx.wear.protolayout.modifiers.clickable
import androidx.wear.protolayout.types.LayoutColor
import androidx.wear.protolayout.types.layoutString
import androidx.wear.tiles.RequestBuilders.TileRequest
import androidx.wear.tiles.TileBuilders.Tile
import pl.thelpy.wear.MainActivity
import pl.thelpy.wear.R
import pl.thelpy.wear.ui.theme.WearTokens

/**
 * Layout of the "Oznacz moment" tile (M9 brief §2, W-008): one large tonal button "Oznacz moment" with the
 * subtitle "Coś się teraz dzieje", in the phone's calm accent colors (static theme, not the watch face's dynamic one).
 *
 * The tap goes through a [PendingIntent] of this app to [MarkMomentActivity], which therefore stays unexported.
 * A tile renderer without PendingIntent support gets a [ActionBuilders.LaunchAction] to the exported launcher activity
 * instead, where the in-app button marks the moment (a renderer only launches exported activities).
 */
internal object MarkMomentTile {
    /** Clickable id of the button. */
    const val CLICKABLE_ID: String = "mark_moment"

    /** The tile has no image resources; one fixed version. */
    const val RESOURCES_VERSION: String = "1"

    fun tile(
        context: Context,
        request: TileRequest,
    ): Tile =
        Tile
            .Builder()
            .setResourcesVersion(RESOURCES_VERSION)
            .setTileTimeline(
                Timeline.fromLayoutElement(
                    layout(context, request.deviceConfiguration, onClick(context, request.scope)),
                ),
            ).build()

    fun layout(
        context: Context,
        deviceConfiguration: DeviceParameters,
        onClick: Clickable,
    ): LayoutElement {
        val label = context.getString(R.string.mark_moment_button)
        val subtitle = context.getString(R.string.mark_moment_subtitle)
        return materialScope(
            context = context,
            deviceConfiguration = deviceConfiguration,
            allowDynamicTheme = false,
            defaultColorScheme = TILE_COLORS,
        ) {
            primaryLayout(
                mainSlot = {
                    button(
                        onClick = onClick,
                        labelContent = { text(label.layoutString) },
                        secondaryLabelContent = { text(subtitle.layoutString) },
                        width = expand(),
                        height = expand(),
                        colors = filledTonalButtonColors(),
                    )
                },
            )
        }
    }

    /** The button's tap: [markMomentIntent] where the renderer supports it, the launcher activity otherwise. */
    fun onClick(
        context: Context,
        scope: ProtoLayoutScope?,
    ): Clickable {
        val fallback = ActionBuilders.launchAction(ComponentName(context, MainActivity::class.java))
        return if (scope == null) {
            clickable(action = fallback, id = CLICKABLE_ID)
        } else {
            scope.clickable(markMomentIntent(context), CLICKABLE_ID, fallback)
        }
    }

    /** Opens [MarkMomentActivity] as this app; immutable, one per app. */
    fun markMomentIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context,
            REQUEST_CODE,
            Intent(context, MarkMomentActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private const val REQUEST_CODE = 1

    private val TILE_COLORS =
        ColorScheme(
            primary = LayoutColor(WearTokens.PRIMARY),
            onPrimary = LayoutColor(WearTokens.ON_PRIMARY),
            primaryContainer = LayoutColor(WearTokens.PRIMARY_CONTAINER),
            onPrimaryContainer = LayoutColor(WearTokens.ON_PRIMARY_CONTAINER),
            surfaceContainer = LayoutColor(WearTokens.SURFACE_MUTED),
            onSurface = LayoutColor(WearTokens.TEXT_PRIMARY),
            onSurfaceVariant = LayoutColor(WearTokens.TEXT_SECONDARY),
            background = LayoutColor(WearTokens.BACKGROUND),
            onBackground = LayoutColor(WearTokens.TEXT_PRIMARY),
            outline = LayoutColor(WearTokens.OUTLINE),
        )
}
