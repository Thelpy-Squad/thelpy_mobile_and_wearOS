package pl.thelpy.wear.link

import javax.inject.Inject

/**
 * Whether a nearby phone runs Thelpy, for "Telefon: połączony/brak" on the status screen (W-011). The same lookup the
 * send path uses ([MessageSender.nearbyPhoneNode]: capability `thelpy_phone`, `isNearby` only), so the screen says
 * "połączony" exactly when a flush would reach the phone. Asked on screen open and then rarely (no busy loop).
 */
internal fun interface PhonePresence {
    suspend fun isPhoneNearby(): Boolean
}

/** [PhonePresence] through the Data Layer sender. */
internal class SenderPhonePresence
    @Inject
    constructor(
        private val sender: MessageSender,
    ) : PhonePresence {
        override suspend fun isPhoneNearby(): Boolean = sender.nearbyPhoneNode() != null
    }
