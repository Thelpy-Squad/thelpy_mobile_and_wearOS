package pl.thelpy.wear.arousal

/** Arousal field test (debug builds only): where the runner puts each step's verdict ([VerdictOutbox]). */
internal interface VerdictQueue {
    /** Stores [verdict] (persisted; replaces a stored verdict with the same `t`). */
    suspend fun add(verdict: WireVerdict)

    /**
     * Sends what is due to the nearby phone; returns at once when a send is already running. Never throws for an I/O
     * or Data Layer failure (the verdicts stay for the next call).
     */
    suspend fun sendPending()

    /** "Usuń dane z zegarka": forgets every verdict and the sent counter. */
    suspend fun clear()
}
