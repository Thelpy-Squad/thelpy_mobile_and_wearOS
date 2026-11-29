package pl.thelpy.wear

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.wear.link.AckRoute
import pl.thelpy.wear.sensing.RawReadingListener
import pl.thelpy.wear.service.WatchDataEraser
import java.io.IOException
import javax.inject.Inject

/**
 * Arousal field test (D-099) release guard, compiled side: the release graph binds nothing to the model's hooks, so
 * the sensing pipeline calls no reading listener, "Usuń dane z zegarka" runs no extra eraser and `AckHandler` has no
 * route for the verdict acks (it ignores every unknown path: `AckRouteTest`); the model file and the model's classes
 * are not in the release variant at all. The debug counterpart
 * (`ArousalModelBindingTest`) shows the same lookups succeed there.
 */
@HiltAndroidTest
@Config(application = HiltTestApplication::class)
@RunWith(AndroidJUnit4::class)
internal class ReleaseArousalTest {
    @get:Rule
    val hilt = HiltAndroidRule(this)

    @Inject lateinit var listeners: Set<@JvmSuppressWildcards RawReadingListener>

    @Inject lateinit var erasers: Set<@JvmSuppressWildcards WatchDataEraser>

    @Inject lateinit var routes: Set<@JvmSuppressWildcards AckRoute>

    @Before
    fun setUp() {
        hilt.inject()
    }

    @Test
    fun theArousalFlagIsOff() {
        assertFalse(BuildConfig.AROUSAL_TEST)
    }

    @Test
    fun noHookHasABinding() {
        assertEquals(emptySet<RawReadingListener>(), listeners)
        assertEquals(emptySet<WatchDataEraser>(), erasers)
        assertEquals(emptySet<AckRoute>(), routes)
    }

    @Test
    fun theModelFileIsNotAnAsset() {
        val assets = ApplicationProvider.getApplicationContext<Context>().assets
        val opened =
            try {
                assets.open(MODEL_ASSET).close()
                true
            } catch (_: IOException) {
                false
            }

        assertFalse("$MODEL_ASSET is in the release assets", opened)
    }

    @Test
    fun theModelClassesAreNotInTheReleaseVariant() {
        val present =
            DEBUG_ONLY_CLASSES.filter { name ->
                try {
                    Class.forName(name)
                    true
                } catch (_: ClassNotFoundException) {
                    false
                }
            }

        assertEquals(emptyList<String>(), present)
    }

    private companion object {
        const val MODEL_ASSET = "arousal/app_field.json"

        val DEBUG_ONLY_CLASSES =
            listOf(
                "pl.thelpy.wear.arousal.ArousalRunner",
                "pl.thelpy.wear.arousal.ReadingMapper",
                "pl.thelpy.wear.arousal.VerdictOutbox",
                "pl.thelpy.wear.arousal.VerdictAckRoute",
                "pl.thelpy.wear.arousal.ArousalVerdictCodec",
                "pl.thelpy.wear.arousal.WireVerdict",
                "pl.thelpy.wear.arousal.AssetArousalModelSource",
                "pl.thelpy.wear.di.ArousalModelModule",
                "pl.thelpy.wear.di.ArousalModelBindings",
                "pl.thelpy.wear.arousal.ArousalPaths",
                "pl.thelpy.wear.arousal.VerdictQueue",
                "pl.thelpy.wear.arousal.ArousalLog",
                "pl.thelpy.wear.arousal.AndroidArousalLog",
                "pl.thelpy.wear.arousal.ArousalDirectory",
                "pl.thelpy.wear.arousal.engine.ArousalStepper",
                "pl.thelpy.wear.arousal.engine.RawBuffer",
                "pl.thelpy.wear.arousal.engine.ModelSpec",
                "pl.thelpy.wear.arousal.engine.PersonBaseline",
                "pl.thelpy.wear.arousal.engine.FilePdevStore",
                "pl.thelpy.wear.arousal.engine.StepResult",
            )
    }
}
