package pl.thelpy.core.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class WidgetTypeTest {
    @Test
    fun fromWire_mapsEveryKnownName() {
        WidgetType.entries.filter { it != WidgetType.UNKNOWN }.forEach { type ->
            assertEquals(type, WidgetType.fromWire(type.name))
        }
    }

    @Test
    fun fromWire_mapsContractNames() {
        assertEquals(WidgetType.MOMENTS, WidgetType.fromWire("MOMENTS"))
        assertEquals(WidgetType.WELLBEING_RATING, WidgetType.fromWire("WELLBEING_RATING"))
        assertEquals(WidgetType.HOMEWORK, WidgetType.fromWire("HOMEWORK"))
        assertEquals(WidgetType.NOTES, WidgetType.fromWire("NOTES"))
        assertEquals(WidgetType.INSIGHT, WidgetType.fromWire("INSIGHT"))
    }

    @ParameterizedTest
    @ValueSource(strings = ["MEDITATION_V2", "UNKNOWN", "", " ", "moments", " MOMENTS", "MOMENTS "])
    fun fromWire_mapsAnythingElseToUnknown(wire: String) {
        assertEquals(WidgetType.UNKNOWN, WidgetType.fromWire(wire))
    }

    @Test
    fun fromWire_null_isUnknown() {
        assertEquals(WidgetType.UNKNOWN, WidgetType.fromWire(null))
    }
}
