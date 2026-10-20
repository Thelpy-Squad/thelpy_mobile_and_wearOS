package pl.thelpy.feature.rating

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.model.Feelings

@RunWith(AndroidJUnit4::class)
class FeelingLabelsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun everyFeelingHasAUniqueSpecLabel() {
        val labels = Feelings.all.map { key -> context.getString(checkNotNull(feelingLabelRes(key)) { key }) }

        // SPEC §9.3, sentence case.
        assertEquals(
            listOf(
                "Spokój",
                "Radość",
                "Ulga",
                "Wdzięczność",
                "Ciekawość",
                "Zmęczenie",
                "Smutek",
                "Samotność",
                "Obojętność",
                "Wstyd",
                "Niepokój",
                "Lęk",
                "Złość",
                "Frustracja",
                "Przytłoczenie",
            ),
            labels,
        )
        assertEquals(labels.size, labels.toSet().size)
    }

    @Test
    fun unknownKeyHasNoLabel() {
        assertNull(feelingLabelRes("nostalgia_v2"))
    }
}
