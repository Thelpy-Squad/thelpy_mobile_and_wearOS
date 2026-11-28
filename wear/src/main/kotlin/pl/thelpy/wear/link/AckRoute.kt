package pl.thelpy.wear.link

/**
 * Arousal field test hook (D-099): one more ack path for [AckHandler] (under the listener's `/thelpy/ack` filter).
 * Main declares the empty set (`ArousalHooksModule`); only debug builds contribute a route (the model's verdict acks),
 * so in release every path other than the batch and raw-file acks stays ignored.
 */
internal interface AckRoute {
    /** The exact message path this route handles. */
    val path: String

    /** `true` when [payload] acknowledged something that is now deleted. */
    suspend fun onAck(payload: ByteArray): Boolean
}
