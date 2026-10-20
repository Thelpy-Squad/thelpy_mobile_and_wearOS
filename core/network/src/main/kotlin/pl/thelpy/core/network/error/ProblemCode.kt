package pl.thelpy.core.network.error

/** Problem `code` values of contract v0 (`Problem.code` is a free string; unknown codes are generic errors). */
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
}
