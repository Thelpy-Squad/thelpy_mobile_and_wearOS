package pl.thelpy.wear.moment

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import pl.thelpy.wear.link.MarkResult
import pl.thelpy.wear.link.PhoneLink
import javax.inject.Inject

/**
 * "Oznacz moment" (M9 brief §4), shared by the tile ([MarkMomentActivity]) and the in-app button (W-011): a new
 * moment mark goes to the nearby phone at once and takes the pending batches with it, or waits in the outbox when no
 * phone is nearby. Then a short haptic confirms it; the caller shows "Zapisano moment" in both cases, because the
 * mark is stored on the watch either way.
 */
internal fun interface MarkMoment {
    suspend operator fun invoke(): MarkResult
}

internal class DefaultMarkMoment
    @Inject
    constructor(
        private val link: PhoneLink,
        private val haptics: Haptics,
    ) : MarkMoment {
        override suspend fun invoke(): MarkResult {
            // The user already tapped: leaving the screen must not cancel storing (and sending) the mark.
            val result = withContext(NonCancellable) { link.markMoment() }
            haptics.confirm()
            return result
        }
    }
