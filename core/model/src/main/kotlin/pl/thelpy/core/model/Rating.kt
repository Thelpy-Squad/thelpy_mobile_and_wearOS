package pl.thelpy.core.model

import java.time.LocalDate

/**
 * Daily wellbeing rating. Local only — never leaves the phone (SPEC §7.1).
 *
 * @property face 1 (Bardzo trudny) … 5 (Dobry); a day without a rating has no [Rating].
 * @property feelings keys from [Feelings] (unknown keys are kept, the list may change).
 */
public data class Rating(
    val date: LocalDate,
    val face: Int,
    val feelings: Set<String>,
) {
    init {
        require(face in FACE_RANGE) { "face must be in $FACE_RANGE, was $face" }
    }

    public companion object {
        public const val FACE_MIN: Int = 1
        public const val FACE_MAX: Int = 5
        public val FACE_RANGE: IntRange = FACE_MIN..FACE_MAX
    }
}
