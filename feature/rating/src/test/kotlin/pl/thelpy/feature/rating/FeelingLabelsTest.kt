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

        // SPEC §9.3 (D-095), sentence case: 10 pleasant, then 10 difficult.
        assertEquals(
            listOf(
                "Radość",
                "Spokój",
                "Ulga",
                "Wdzięczność",
                "Ciekawość",
                "Energia",
                "Pewność siebie",
                "Duma",
                "Bliskość",
                "Nadzieja",
                "Niepokój",
                "Lęk",
                "Złość",
                "Frustracja",
                "Przytłoczenie",
                "Smutek",
                "Samotność",
                "Wstyd",
                "Poczucie winy",
                "Zmęczenie",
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
