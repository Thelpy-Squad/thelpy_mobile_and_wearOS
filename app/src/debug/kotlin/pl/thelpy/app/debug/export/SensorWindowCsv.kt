package pl.thelpy.app.debug.export

import pl.thelpy.core.model.SensorWindow

/**
 * Debug CSV export format (T-065), the same as the `:core:sensing` golden vectors (see `core/sensing/README.md`):
 * one `sensor_window` row per line, `window_start` in UTC ISO-8601, numbers with `.` as decimal separator, an empty
 * cell for `null`, `valid` as `true`/`false`, oldest window first.
 */
internal object SensorWindowCsv {
    const val HEADER: String = "window_start,rmssd,mean_hr,eda_level,motion,valid"

    fun write(
        windows: Iterable<SensorWindow>,
        out: Appendable,
    ) {
        out.append(HEADER).append(NEWLINE)
        windows.forEach { window ->
            out
                .append(window.windowStart.toString())
                .append(SEPARATOR)
                .append(window.rmssd.cell())
                .append(SEPARATOR)
                .append(window.meanHr.cell())
                .append(SEPARATOR)
                .append(window.edaLevel.cell())
                .append(SEPARATOR)
                .append(window.motion.cell())
                .append(SEPARATOR)
                .append(window.valid.toString())
                .append(NEWLINE)
        }
    }

    /** `Double.toString` is locale-independent (always `.`), unlike `String.format`. */
    private fun Double?.cell(): String = this?.toString().orEmpty()

    private const val SEPARATOR = ','
    private const val NEWLINE = '\n'
}
