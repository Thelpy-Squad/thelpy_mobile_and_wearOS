package pl.thelpy.feature.rating

import android.content.res.Configuration
import androidx.annotation.PluralsRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

private val POLISH: Locale = Locale.forLanguageTag("pl-PL")

/**
 * Like `pluralStringResource`, but the quantity is chosen with Polish plural rules (one / few / many) whatever the
 * device locale (D-031): the strings exist in Polish only, so English rules would pick "other" ("14 dnia").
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
