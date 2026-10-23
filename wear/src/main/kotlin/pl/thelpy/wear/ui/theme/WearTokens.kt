package pl.thelpy.wear.ui.theme

/**
 * The phone's dark color tokens (`ThelpyColors` dark palette in `:core:designsystem`) as ARGB, for the watch: `:wear`
 * may not depend on the phone design system, and a watch is always dark. One source for the Compose theme
 * ([ThelpyWearTheme]) and the ProtoLayout tile colors, so both look like the phone app. Calm greens only: no
 * error/alarm colors, the watch never shows stress information.
 */
internal object WearTokens {
    /** Phone dark `background`. */
    const val BACKGROUND: Int = 0xFF161A18.toInt()

    /** Phone dark `surface`. */
    const val SURFACE: Int = 0xFF1F2421.toInt()

    /** Phone dark `surfaceMuted`. */
    const val SURFACE_MUTED: Int = 0xFF282E2A.toInt()

    /** Phone dark `primary`. */
    const val PRIMARY: Int = 0xFF8FC1A8.toInt()

    /** Phone dark `onPrimary`. */
    const val ON_PRIMARY: Int = 0xFF0F241A.toInt()

    /** Phone dark `primaryContainer`. */
    const val PRIMARY_CONTAINER: Int = 0xFF2C4537.toInt()

    /** Phone dark `onPrimaryContainer`. */
    const val ON_PRIMARY_CONTAINER: Int = 0xFFCFE6D8.toInt()

    /** Phone dark `textPrimary`. */
    const val TEXT_PRIMARY: Int = 0xFFECEAE4.toInt()

    /** Phone dark `textSecondary`. */
    const val TEXT_SECONDARY: Int = 0xFFA9B2AC.toInt()

    /** Phone dark `outline`. */
    const val OUTLINE: Int = 0xFF39403B.toInt()

    /** Phone dark `secondary` (decoration). */
    const val SECONDARY: Int = 0xFF7E9A82.toInt()

    /** Phone dark `outlineStrong` (control borders). */
    const val OUTLINE_STRONG: Int = 0xFF7D877F.toInt()
}
