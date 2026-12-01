package pl.thelpy.wear.arousal

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.wear.arousal.engine.ModelSpec
import pl.thelpy.wear.link.AckHandler
import pl.thelpy.wear.link.AckRoute
import pl.thelpy.wear.sensing.RawReadingListener
import pl.thelpy.wear.service.DeleteWatchData
import pl.thelpy.wear.service.WatchDataEraser
import javax.inject.Inject

/**
 * Arousal field test, debug graph: the model runner is the one reading listener and eraser, the verdict outbox's route
 * the one ack route, and the model file is an asset that parses. The release counterpart (`ReleaseArousalTest`) shows
 * the same lookups find nothing there.
 */
@HiltAndroidTest
@Config(application = HiltTestApplication::class)
@RunWith(AndroidJUnit4::class)
internal class ArousalModelBindingTest {
    @get:Rule
    val hilt = HiltAndroidRule(this)

    @Inject lateinit var listeners: Set<@JvmSuppressWildcards RawReadingListener>

    @Inject lateinit var erasers: Set<@JvmSuppressWildcards WatchDataEraser>

    @Inject lateinit var routes: Set<@JvmSuppressWildcards AckRoute>

    @Inject lateinit var runner: ArousalRunner

    @Inject lateinit var outbox: VerdictOutbox

    @Inject lateinit var acks: AckHandler

    @Inject lateinit var deleteWatchData: DeleteWatchData

    @Before
    fun setUp() {
        hilt.inject()
    }

    @Test
    fun theRunnerAndTheVerdictRouteAreTheHooks() {
        assertEquals(setOf<Any>(runner), listeners.toSet<Any>())
        assertEquals(setOf<Any>(runner), erasers.toSet<Any>())
        assertEquals(listOf(ArousalPaths.ACK), routes.map { it.path })
        assertTrue(routes.single() is VerdictAckRoute)
    }

    @Test
    fun theModelFileIsAnAssetThatParses() {
        val source = AssetArousalModelSource(ApplicationProvider.getApplicationContext<Context>())

        assertEquals("app_field", ModelSpec.parse(source.read()).name)
    }

    @Test
    fun anAckRemovesTheVerdictAndDeleteAllEmptiesTheQueue() =
        runBlocking {
            outbox.clear()
            outbox.add(verdict(T))
            outbox.add(verdict(T + STEP))

            assertTrue(acks.onMessage(ArousalPaths.ACK, ArousalVerdictCodec.encodeAck(listOf(T))))
            assertEquals(listOf(T + STEP), outbox.pending().map { it.t })

            deleteWatchData()

            assertEquals(emptyList<WireVerdict>(), outbox.pending())
        }

    private fun verdict(t: Long) =
        WireVerdict(
            t = t,
            p = null,
            fired = false,
            worn = false,
            imputed = 0,
            model = "app_field",
            version = "v",
            computeMs = 1,
        )

    private companion object {
        /** Near the test clock's default instant, so the 24 h retention keeps them. */
        val T: Long =
            pl.thelpy.core.testing.jvm
                .TestClock()
                .millis() / STEP * STEP
        const val STEP = 30_000L
    }
}
