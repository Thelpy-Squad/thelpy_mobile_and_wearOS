package pl.thelpy.core.model

import java.time.LocalTime

/**
 * The moment prompt settings in effect (P19, SPEC §10.3 step 5): the patient's overrides from [AppSettings] over the
 * therapist's [MomentDefaults] from the config (D-025). Local only.
 */
public data class MomentPromptSettings(
    /** Automatic moments per day that may ask "Chcesz zapisać, co się działo?" (0–5). */
    val dailyPromptLimit: Int,
    /** "Tylko zapisuj, nie pytaj": automatic moments are always saved silently. */
    val onlyRecord: Boolean,
    val quietHoursStart: LocalTime,
    val quietHoursEnd: LocalTime,
) {
    /**
     * Whether the wall-clock [time] (Europe/Warsaw) falls into the quiet hours `[start, end)`. The range may wrap
     * around midnight (22:00–07:00); `start == end` means no quiet hours.
     */
    public fun isQuiet(time: LocalTime): Boolean =
        when {
            quietHoursStart == quietHoursEnd -> false
            quietHoursStart.isBefore(quietHoursEnd) -> !time.isBefore(quietHoursStart) && time.isBefore(quietHoursEnd)
            else -> !time.isBefore(quietHoursStart) || time.isBefore(quietHoursEnd)
        }

    public companion object {
        /** SPEC P19 defaults, used until the first config arrives. */
        public val FALLBACK_DEFAULTS: MomentDefaults =
            MomentDefaults(
                dailyPromptLimit = 3,
                quietHoursStart = LocalTime.of(22, 0),
                quietHoursEnd = LocalTime.of(7, 0),
            )

        /** The overrides of [settings] (`null` = not set) over [defaults] ([FALLBACK_DEFAULTS] without a config). */
        public fun resolve(
            settings: AppSettings,
            defaults: MomentDefaults?,
        ): MomentPromptSettings {
            val base = defaults ?: FALLBACK_DEFAULTS
            return MomentPromptSettings(
                dailyPromptLimit =
                    (settings.momentPromptLimit ?: base.dailyPromptLimit).coerceIn(AppSettings.PROMPT_LIMIT_RANGE),
                onlyRecord = settings.onlyRecordMode,
                quietHoursStart = settings.quietHoursStart ?: base.quietHoursStart,
                quietHoursEnd = settings.quietHoursEnd ?: base.quietHoursEnd,
            )
        }
    }
}
