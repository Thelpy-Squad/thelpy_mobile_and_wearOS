package pl.thelpy.core.designsystem.component

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector

/** Item attached to a note section, e.g. a moment taken to the session ("Moment z 14:20"). */
@Immutable
public data class NoteItem(
    val id: String,
    val text: String,
    val icon: ImageVector? = null,
)
