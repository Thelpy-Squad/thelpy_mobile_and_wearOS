package pl.thelpy.core.model

/**
 * The working list of feelings (SPEC §9.3), the single place where it is defined — it will change after
 * therapist review.
 *
 * Values are stable, language-neutral keys stored in Room (`rating_feeling`, `moment_feeling`). Polish labels
 * live in `strings.xml` of the module that renders them, as `feeling_<key>`:
 *
 * | Row | Keys → labels |
 * | --- | --- |
 * | 1 | calm spokój · joy radość · relief ulga · gratitude wdzięczność · curiosity ciekawość |
 * | 2 | tiredness zmęczenie · sadness smutek · loneliness samotność · indifference obojętność · shame wstyd |
 * | 3 | unease niepokój · fear lęk · anger złość · frustration frustracja · overwhelm przytłoczenie |
 *
 * Removing a key never invalidates stored data: ratings and moments keep unknown keys.
 */
public object Feelings {
    public const val CALM: String = "calm"
    public const val JOY: String = "joy"
    public const val RELIEF: String = "relief"
    public const val GRATITUDE: String = "gratitude"
    public const val CURIOSITY: String = "curiosity"

    public const val TIREDNESS: String = "tiredness"
    public const val SADNESS: String = "sadness"
    public const val LONELINESS: String = "loneliness"
    public const val INDIFFERENCE: String = "indifference"
    public const val SHAME: String = "shame"

    public const val UNEASE: String = "unease"
    public const val FEAR: String = "fear"
    public const val ANGER: String = "anger"
    public const val FRUSTRATION: String = "frustration"
    public const val OVERWHELM: String = "overwhelm"

    /** Rows in display order (three rows of chips). */
    public val rows: List<List<String>> =
        listOf(
            listOf(CALM, JOY, RELIEF, GRATITUDE, CURIOSITY),
            listOf(TIREDNESS, SADNESS, LONELINESS, INDIFFERENCE, SHAME),
            listOf(UNEASE, FEAR, ANGER, FRUSTRATION, OVERWHELM),
        )

    /** All keys in display order. */
    public val all: List<String> = rows.flatten()

    public fun isKnown(key: String): Boolean = key in all
}
