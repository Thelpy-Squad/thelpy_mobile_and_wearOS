package pl.thelpy.core.notifications

/**
 * The survey notifications, one per slot (arousal field test): a MODEL survey never replaces an unanswered RANDOM one,
 * and the other way round. Each slot has its own notification id, and the id doubles as the request code of its deep
 * link, so the two links stay distinct.
 */
public enum class SurveyPromptSlot {
    /** The scheduled random prompts (`random-…` rows). */
    RANDOM,

    /** The prompts of the watch model's alerts (`model-<t>` rows); only the debug build posts them. */
    MODEL,
}
