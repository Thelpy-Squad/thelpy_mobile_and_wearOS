package pl.thelpy.core.designsystem.icon

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Eco
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Every icon of the app (SPEC §3.3). Implementation: `Icons.Rounded.*` from material-icons-extended (D-002); swapping
 * to imported Material Symbols vector drawables only changes this object.
 */
public object ThelpyIcons {
    /** Crisis help ("Pomoc"). */
    public val Help: ImageVector get() = Icons.Rounded.SupportAgent

    /** Moment (stress episode or manual mark). */
    public val Moment: ImageVector get() = Icons.Rounded.Bolt

    /** Moment source: watch. */
    public val Watch: ImageVector get() = Icons.Rounded.Watch

    /** Moment source: manual mark. */
    public val Manual: ImageVector get() = Icons.Rounded.TouchApp

    /** Therapy session. */
    public val Session: ImageVector get() = Icons.Rounded.EventAvailable

    /** Privacy, locked settings. */
    public val Privacy: ImageVector get() = Icons.Rounded.Lock

    /** Learning period. */
    public val Learning: ImageVector get() = Icons.Rounded.Eco

    /** Done, selected. */
    public val Check: ImageVector get() = Icons.Rounded.Check

    /** Top bar back navigation (mirrored in RTL). */
    public val Back: ImageVector get() = Icons.AutoMirrored.Rounded.ArrowBack

    /** Profile and privacy settings. */
    public val Profile: ImageVector get() = Icons.Rounded.AccountCircle

    /** Add (e.g. take to session). */
    public val Add: ImageVector get() = Icons.Rounded.Add

    /** Close a sheet or dismiss. */
    public val Close: ImageVector get() = Icons.Rounded.Close

    /** Neutral information. */
    public val Info: ImageVector get() = Icons.Rounded.Info

    /** Scan a QR code. */
    public val QrCode: ImageVector get() = Icons.Rounded.QrCodeScanner

    /** Bottom tab "Dziś". */
    public val Today: ImageVector get() = Icons.Rounded.Today

    /** Bottom tab "Notes". */
    public val Notes: ImageVector get() = Icons.Rounded.EditNote

    /** Bottom tab "Terapia". */
    public val Therapy: ImageVector get() = Icons.Rounded.Spa

    /** Call a helpline. */
    public val Call: ImageVector get() = Icons.Rounded.Call

    /** Open a helpline chat (mirrored in RTL). */
    public val Chat: ImageVector get() = Icons.AutoMirrored.Rounded.Chat

    /** Screen settings (e.g. the moments gear → P19). */
    public val Settings: ImageVector get() = Icons.Rounded.Settings

    /** Calendar of ratings and visits (D-097). */
    public val Calendar: ImageVector get() = Icons.Rounded.CalendarMonth

    /** Previous month / period (mirrored in RTL). */
    public val Previous: ImageVector get() = Icons.AutoMirrored.Rounded.KeyboardArrowLeft

    /** Next month / period (mirrored in RTL). */
    public val Next: ImageVector get() = Icons.AutoMirrored.Rounded.KeyboardArrowRight
}
