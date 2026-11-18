package pl.thelpy.core.model

import java.time.Duration
import java.time.Instant
import java.time.LocalTime

/** Widget types the therapist can enable (SPEC §7.2). Any type this client does not know maps to [UNKNOWN]. */
public enum class WidgetType {
    MOMENTS,
    WELLBEING_RATING,
    HOMEWORK,
    NOTES,
    INSIGHT,
    EXERCISES,
    QUESTIONNAIRES,
    UNKNOWN,
    ;

    public companion object {
        private val byWire: Map<String, WidgetType> = entries.filter { it != UNKNOWN }.associateBy { it.name }

        /**
         * Maps the free-string `WidgetConfig.type` of the contract to a [WidgetType]. Matching is exact
         * (case-sensitive, the wire format uses upper-case names); anything else — `null`, blank strings,
         * `"UNKNOWN"` and future types such as `"MEDITATION_V2"` — becomes [UNKNOWN], which the app ignores.
         */
        public fun fromWire(value: String?): WidgetType = value?.let(byWire::get) ?: UNKNOWN
    }
}

public enum class TherapyStatus { ACTIVE, ENDED }

/** Configuration chosen by the therapist (`GET /patient/config`, SPEC §8). Read-only on the phone. */
public data class PatientConfig(
    val version: Int,
    val alias: String,
    val therapistName: String,
    val therapyStatus: TherapyStatus,
    /** Enabled, known widgets only ([WidgetType.UNKNOWN] and disabled widgets are dropped when mapping). */
    val widgets: Set<WidgetType>,
    val sessions: List<Session>,
    val noteSections: List<NoteSectionDef>,
    val helplines: List<Helpline>,
    val learningPeriodDays: Int,
    val momentDefaults: MomentDefaults,
    /** Emotions defined by the therapist (`GET /patient/config/emotions`, D-096); empty = the built-in [Feelings]. */
    val emotions: List<ConfiguredEmotion> = emptyList(),
)

public enum class EmotionValence { POSITIVE, NEGATIVE }

/** One emotion of the therapist's list: stable [key], Polish [label], section by [valence], display [order]. */
public data class ConfiguredEmotion(
    val key: String,
    val label: String,
    val valence: EmotionValence,
    val order: Int,
)

/** A scheduled therapy session. [startsAt] is an absolute instant; calendar logic uses Europe/Warsaw. */
public data class Session(
    val id: String,
    val startsAt: Instant,
    val durationMinutes: Int,
) {
    public val endsAt: Instant get() = startsAt.plus(Duration.ofMinutes(durationMinutes.toLong()))
}

/** A note section defined by the therapist; [custom] sections are shown with the "Od terapeuty" label. */
public data class NoteSectionDef(
    val key: String,
    val title: String,
    val custom: Boolean,
    val order: Int,
)

public data class Helpline(
    val id: String,
    val name: String,
    val number: String,
    val availability: String?,
    val chatLabel: String?,
    val chatUrl: String?,
    val emphasized: Boolean,
    val order: Int,
)

/** Defaults for automatic moment prompts; the patient may override them in settings. */
public data class MomentDefaults(
    /** Maximum number of moment prompts per day (0–5, SPEC P19). */
    val dailyPromptLimit: Int,
    val quietHoursStart: LocalTime,
    val quietHoursEnd: LocalTime,
)
