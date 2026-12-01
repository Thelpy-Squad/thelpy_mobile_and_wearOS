package pl.thelpy.wear.arousal

import java.io.File

/**
 * Arousal field test (debug builds only): `filesDir/arousal-model/`, where the person baseline (`pdev-*`) and the
 * verdict queue (`verdicts.json`) live. Not backed up (the backup rules exclude every domain).
 */
internal class ArousalDirectory(
    val root: File,
)
