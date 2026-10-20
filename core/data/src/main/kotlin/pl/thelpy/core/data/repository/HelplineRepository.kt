package pl.thelpy.core.data.repository

import android.content.Context
import androidx.annotation.StringRes
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import pl.thelpy.core.data.R
import pl.thelpy.core.model.Helpline
import javax.inject.Inject

/** Crisis helplines for P28: from the cached config, or the bundled list (SPEC §9.4) — always available offline. */
public interface HelplineRepository {
    /** Never empty, sorted by `order` (the emphasized 112 first in the bundled list). */
    public val helplines: Flow<List<Helpline>>
}

internal class DefaultHelplineRepository
    @Inject
    constructor(
        configRepository: ConfigRepository,
        bundled: BundledHelplines,
    ) : HelplineRepository {
        override val helplines: Flow<List<Helpline>> =
            configRepository.config
                .map { config ->
                    config?.helplines?.takeIf { it.isNotEmpty() }?.sortedBy { it.order } ?: bundled.all
                }.distinctUntilChanged()
    }

/**
 * SPEC §9.4: the fallback shipped with the app (same content as the default config fixture). Names and availability
 * are user-facing text, so they live in `strings.xml`; numbers and chat addresses are data.
 */
internal class BundledHelplines
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        val all: List<Helpline> by lazy {
            listOf(
                helpline("bundled-112", R.string.helpline_emergency_name, "112")
                    .copy(availability = text(R.string.helpline_emergency_availability), emphasized = true),
                helpline("bundled-116123", R.string.helpline_adults_name, "116 123")
                    .copy(availability = text(R.string.helpline_adults_availability))
                    .withChat("116sos.pl"),
                helpline("bundled-800702222", R.string.helpline_crisis_center_name, "800 70 22 22")
                    .withChat("centrumwsparcia.pl"),
                helpline("bundled-116111", R.string.helpline_youth_name, "116 111")
                    .withChat("116111.pl"),
            ).mapIndexed { index, helpline -> helpline.copy(order = index + 1) }
        }

        private fun text(
            @StringRes id: Int,
        ): String = context.getString(id)

        private fun helpline(
            id: String,
            @StringRes name: Int,
            number: String,
        ): Helpline =
            Helpline(
                id = id,
                name = text(name),
                number = number,
                availability = text(R.string.helpline_round_the_clock),
                chatLabel = null,
                chatUrl = null,
                emphasized = false,
                order = 0,
            )

        private fun Helpline.withChat(domain: String): Helpline = copy(chatLabel = domain, chatUrl = "https://$domain")
    }
