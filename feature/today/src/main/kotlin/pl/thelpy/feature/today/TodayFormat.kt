package pl.thelpy.feature.today

import android.content.res.Configuration
import androidx.annotation.PluralsRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The UI is Polish only (CLAUDE.md), so dates and plural forms follow Polish rules whatever the device locale. */
private val POLISH: Locale = Locale.forLanguageTag("pl-PL")

private val SESSION_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, d MMMM", POLISH)
private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", POLISH)

/** "czwartek, 5 marca". */
internal fun formatSessionDate(date: LocalDate): String = SESSION_DATE.format(date)

/** "17:00". */
internal fun formatTime(time: LocalTime): String = TIME.format(time)

/**
 * Like `pluralStringResource`, but the quantity is chosen with Polish plural rules (one / few / many) even on a device
 * set to another language: the strings exist in Polish only, so English rules would pick "other" for 2–4.
 */
@Composable
internal fun polishPluralStringResource(
    @PluralsRes id: Int,
    count: Int,
    vararg formatArgs: Any,
): String {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val resources =
        remember(context, configuration) {
            val polish = Configuration(configuration).apply { setLocale(POLISH) }
            context.createConfigurationContext(polish).resources
        }
    return resources.getQuantityString(id, count, *formatArgs)
}
