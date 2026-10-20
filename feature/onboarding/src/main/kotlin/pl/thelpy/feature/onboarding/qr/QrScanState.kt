package pl.thelpy.feature.onboarding.qr

/** P04 states (SPEC §5.2). */
internal enum class QrScanState {
    /** Camera preview inside the rounded frame, with a hint. */
    Scanning,

    /** No camera permission: EmptyState + "Otwórz ustawienia". */
    PermissionDenied,
}
