package pl.thelpy.core.designsystem.component

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector

/** One bottom tab: stable [id] (route key), visible [label] and [icon]. */
@Immutable
public data class NavItem(
    val id: String,
    val label: String,
    val icon: ImageVector,
)
