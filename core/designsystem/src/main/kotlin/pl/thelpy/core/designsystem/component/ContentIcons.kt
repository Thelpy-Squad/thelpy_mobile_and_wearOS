package pl.thelpy.core.designsystem.component

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Eco
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Icons used by the content components (T-015), from the Rounded set (SPEC §3.3, D-002). Kept in one place so they
 * can be folded into the shared `ThelpyIcons` object (T-013) without touching the components' logic.
 */
internal object ContentIcons {
    val Check: ImageVector get() = Icons.Rounded.Check
    val Learning: ImageVector get() = Icons.Rounded.Eco
    val Privacy: ImageVector get() = Icons.Rounded.Lock
    val Info: ImageVector get() = Icons.Rounded.Info
    val Session: ImageVector get() = Icons.Rounded.EventAvailable
    val Watch: ImageVector get() = Icons.Rounded.Watch
    val Manual: ImageVector get() = Icons.Rounded.TouchApp
    val Call: ImageVector get() = Icons.Rounded.Call
    val Chat: ImageVector get() = Icons.AutoMirrored.Rounded.Chat
}
