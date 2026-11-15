package pl.thelpy.feature.calendar

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.model.Feelings
import java.time.LocalDate
import java.time.LocalTime

@RunWith(AndroidJUnit4::class)
class CalendarLabelsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    /** Same labels as the rating flow (SPEC §9.3, D-095), retired "Obojętność" included for stored ratings. */
    @Test
    fun everyKnownFeelingHasAUniqueLabel() {
        val labels = Feelings.known.map { key -> context.getString(checkNotNull(feelingLabelRes(key)) { key }) }

        assertEquals("Radość", labels.first())
        assertEquals("Obojętność", labels.last())
        assertEquals(Feelings.known.size, labels.toSet().size)
        assertNull(feelingLabelRes("nostalgia_v2"))
    }

    @Test
    fun facesUseTheSpecLabels() {
        assertEquals(
            listOf("Bardzo trudny", "Trudny", "Różnie", "Dość dobry", "Dobry"),
            (1..5).map { context.getString(faceLabelRes(it)) },
        )
    }

    @Test
    fun datesArePolish() {
        val date = LocalDate.of(2026, 3, 5)
        assertEquals("czwartek 5 marca", formatSpokenDay(date))
        assertEquals("Czwartek, 5 marca", formatDayTitle(date))
        assertEquals("09:05", formatTime(LocalTime.of(9, 5)))
    }
}
