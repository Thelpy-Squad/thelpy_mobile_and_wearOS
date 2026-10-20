package pl.thelpy.app.debug.export

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.thelpy.core.model.SensorWindow
import java.time.Instant
import java.util.Locale

/** T-065: the export uses the documented `sensor_window` CSV format (same as the `:core:sensing` golden vectors). */
class SensorWindowCsvTest {
    @Test
    fun writesHeaderAndOneRowPerWindowWithEmptyCellsForNull() {
        val csv = render(WINDOWS)

        assertEquals(
            listOf(
                "window_start,rmssd,mean_hr,eda_level,motion,valid",
                "2026-03-02T08:00:00Z,37.269,74.932,2.008,0.023,true",
                "2026-03-02T08:00:30Z,,,,0.9,false",
            ).joinToString(separator = "\n", postfix = "\n"),
            csv,
        )
    }

    @Test
    fun headerMatchesTheGoldenVectorColumns() {
        assertEquals("window_start,rmssd,mean_hr,eda_level,motion,valid", SensorWindowCsv.HEADER)
    }

    @Test
    fun numbersUseADotInEveryLocale() {
        val default = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("pl-PL"))
            assertEquals("2026-03-02T08:00:00Z,37.269,74.932,2.008,0.023,true", render(WINDOWS.take(1)).lines()[1])
        } finally {
            Locale.setDefault(default)
        }
    }

    @Test
    fun noWindowsIsJustTheHeader() {
        assertEquals(SensorWindowCsv.HEADER + "\n", render(emptyList()))
    }

    private fun render(windows: List<SensorWindow>): String = buildString { SensorWindowCsv.write(windows, this) }

    private companion object {
        val WINDOWS =
            listOf(
                SensorWindow(
                    windowStart = Instant.parse("2026-03-02T08:00:00Z"),
                    rmssd = 37.269,
                    meanHr = 74.932,
                    edaLevel = 2.008,
                    motion = 0.023,
                    valid = true,
                ),
                SensorWindow(
                    windowStart = Instant.parse("2026-03-02T08:00:30Z"),
                    rmssd = null,
                    meanHr = null,
                    edaLevel = null,
                    motion = 0.9,
                    valid = false,
                ),
            )
    }
}
