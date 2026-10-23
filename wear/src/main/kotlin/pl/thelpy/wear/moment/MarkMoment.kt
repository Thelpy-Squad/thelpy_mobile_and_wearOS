package pl.thelpy.wear.moment

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import pl.thelpy.core.model.MomentMarkEvent
import pl.thelpy.wear.link.PhoneLink
import javax.inject.Inject

/**
 * "Oznacz moment" (M9 brief §4), shared by the tile ([MarkMomentActivity]) and the in-app button (W-011): a new
 * moment mark is stored on the watch and a short haptic confirms it at once; the caller shows "Zapisano moment".
 * The link then sends the mark to the nearby phone without waiting for a running batch flush and takes the pending
 * batches with it, or keeps it queued until the phone is reachable again ([PhoneLink.markMoment]).
 */
internal fun interface MarkMoment {
    suspend operator fun invoke(): MomentMarkEvent
}

internal class DefaultMarkMoment
    @Inject
    constructor(
        private val link: PhoneLink,
        private val haptics: Haptics,
    ) : MarkMoment {
        override suspend fun invoke(): MomentMarkEvent {
            // The user already tapped: leaving the screen must not cancel storing the mark (sent in the app scope).
            val mark = withContext(NonCancellable) { link.markMoment() }
            haptics.confirm()
            return mark
        }
    }
