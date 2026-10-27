package pl.thelpy.core.model

/**
 * The list of feelings (SPEC §9.3, D-095), the single place where it is defined: 10 pleasant and 10 difficult, each
 * with high- and low-arousal states, inspired by PANAS (not a scored scale). Nouns, so the labels stay
 * gender-neutral in Polish.
 *
 * Values are stable, language-neutral keys stored in Room (`rating_feeling`, `moment_feeling`). Polish labels
 * live in `strings.xml` of the module that renders them, as `feeling_<key>`:
 *
 * - Pleasant: joy radość · calm spokój · relief ulga · gratitude wdzięczność · curiosity ciekawość · energy energia ·
 *   confidence pewność siebie · pride duma · closeness bliskość · hope nadzieja
 * - Difficult: unease niepokój · fear lęk · anger złość · frustration frustracja · overwhelm przytłoczenie ·
 *   sadness smutek · loneliness samotność · shame wstyd · guilt poczucie winy · tiredness zmęczenie
 * - Retired: indifference obojętność (no longer offered, still shown for stored data)
 *
 * Removing a key never invalidates stored data: ratings and moments keep unknown keys.
 */
public object Feelings {
    public const val JOY: String = "joy"
    public const val CALM: String = "calm"
    public const val RELIEF: String = "relief"
    public const val GRATITUDE: String = "gratitude"
    public const val CURIOSITY: String = "curiosity"
    public const val ENERGY: String = "energy"
    public const val CONFIDENCE: String = "confidence"
    public const val PRIDE: String = "pride"
    public const val CLOSENESS: String = "closeness"
    public const val HOPE: String = "hope"

    public const val UNEASE: String = "unease"
    public const val FEAR: String = "fear"
    public const val ANGER: String = "anger"
    public const val FRUSTRATION: String = "frustration"
    public const val OVERWHELM: String = "overwhelm"
    public const val SADNESS: String = "sadness"
    public const val LONELINESS: String = "loneliness"
    public const val SHAME: String = "shame"
    public const val GUILT: String = "guilt"
    public const val TIREDNESS: String = "tiredness"

    /** Retired by D-095: not offered any more, but stored ratings and moments still show it. */
    public const val INDIFFERENCE: String = "indifference"

    /** Pleasant feelings in display order (two rows of five). */
    public val pleasant: List<String> =
        listOf(JOY, CALM, RELIEF, GRATITUDE, CURIOSITY, ENERGY, CONFIDENCE, PRIDE, CLOSENESS, HOPE)

    /** Difficult feelings in display order (two rows of five). */
    public val difficult: List<String> =
        listOf(UNEASE, FEAR, ANGER, FRUSTRATION, OVERWHELM, SADNESS, LONELINESS, SHAME, GUILT, TIREDNESS)

    /** Rows in display order: two pleasant rows, then two difficult rows. */
    public val rows: List<List<String>> = pleasant.chunked(ROW_SIZE) + difficult.chunked(ROW_SIZE)

    /** All offered keys in display order. */
    public val all: List<String> = pleasant + difficult

    /** Keys no longer offered whose stored values are still shown. */
    public val retired: List<String> = listOf(INDIFFERENCE)

    /** Keys that have a label: offered ones first, then retired ones. */
    public val known: List<String> = all + retired

    public fun isKnown(key: String): Boolean = key in known

    public fun isPleasant(key: String): Boolean = key in pleasant

    private const val ROW_SIZE = 5
}
