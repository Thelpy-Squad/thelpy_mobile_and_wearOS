package pl.thelpy.core.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.time.LocalTime

class MomentPromptSettingsTest {
    private val config = MomentDefaults(dailyPromptLimit = 2, LocalTime.of(23, 0), LocalTime.of(6, 30))

    @Test
    fun resolve_withoutOverrides_usesTheConfigDefaults() {
        val resolved = MomentPromptSettings.resolve(AppSettings(), config)

        assertEquals(MomentPromptSettings(2, onlyRecord = false, LocalTime.of(23, 0), LocalTime.of(6, 30)), resolved)
    }

    @Test
    fun resolve_overridesWinOverTheConfig() {
        val settings =
            AppSettings(
                momentPromptLimit = 0,
                quietHoursStart = LocalTime.of(21, 0),
                quietHoursEnd = LocalTime.of(8, 0),
                onlyRecordMode = true,
            )

        val resolved = MomentPromptSettings.resolve(settings, config)

        assertEquals(MomentPromptSettings(0, onlyRecord = true, LocalTime.of(21, 0), LocalTime.of(8, 0)), resolved)
    }

    @Test
    fun resolve_withoutConfig_usesTheSpecDefaults() {
        val resolved = MomentPromptSettings.resolve(AppSettings(), defaults = null)

        assertEquals(3, resolved.dailyPromptLimit)
        assertEquals(LocalTime.of(22, 0), resolved.quietHoursStart)
        assertEquals(LocalTime.of(7, 0), resolved.quietHoursEnd)
    }

    @Test
    fun resolve_clampsAnOutOfRangeConfigLimit() {
        assertEquals(5, MomentPromptSettings.resolve(AppSettings(), config.copy(dailyPromptLimit = 9)).dailyPromptLimit)
    }

    @ParameterizedTest(name = "{0}–{1} at {2} -> {3}")
    @CsvSource(
        "22:00, 07:00, 21:59, false",
        "22:00, 07:00, 22:00, true",
        "22:00, 07:00, 03:00, true",
        "22:00, 07:00, 06:59, true",
        "22:00, 07:00, 07:00, false",
        "13:00, 15:00, 12:59, false",
        "13:00, 15:00, 13:00, true",
        "13:00, 15:00, 15:00, false",
    )
    fun isQuiet(
        start: String,
        end: String,
        time: String,
        expected: Boolean,
    ) {
        val settings = MomentPromptSettings(3, false, LocalTime.parse(start), LocalTime.parse(end))
        assertEquals(expected, settings.isQuiet(LocalTime.parse(time)))
    }

    @Test
    fun equalStartAndEnd_meansNoQuietHours() {
        val settings = MomentPromptSettings(3, false, LocalTime.of(22, 0), LocalTime.of(22, 0))
        assertFalse(settings.isQuiet(LocalTime.of(22, 0)))
    }
}
