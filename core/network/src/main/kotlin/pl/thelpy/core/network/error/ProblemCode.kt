package pl.thelpy.core.network.error

/**
 * Problem `code` values (`ProblemDetail.code` is a free string; unknown codes are generic errors). The last three are
 * what backend API 1.1.0 sends for unknown resources and invalid input (D-096); the others remain for older servers.
 */
public object ProblemCode {
    public const val INVALID_CODE: String = "INVALID_CODE"
    public const val EXPIRED_CODE: String = "EXPIRED_CODE"
    public const val RATE_LIMITED: String = "RATE_LIMITED"
    public const val INVALID_REFRESH: String = "INVALID_REFRESH"
    public const val UNAUTHORIZED: String = "UNAUTHORIZED"
    public const val TASK_NOT_FOUND: String = "TASK_NOT_FOUND"
    public const val INVALID_WEEK: String = "INVALID_WEEK"
    public const val NOT_SESSION_DAY: String = "NOT_SESSION_DAY"
    public const val INTERNAL_ERROR: String = "INTERNAL_ERROR"
    public const val UNAVAILABLE: String = "UNAVAILABLE"
    public const val NOT_FOUND: String = "NOT_FOUND"
    public const val INVALID_INPUT: String = "INVALID_INPUT"
    public const val VALIDATION_ERROR: String = "VALIDATION_ERROR"

    /** `401`: the patient account was deleted on the server (D-099); the session ends without a refresh. */
    public const val PATIENT_DELETED: String = "PATIENT_DELETED"
}
