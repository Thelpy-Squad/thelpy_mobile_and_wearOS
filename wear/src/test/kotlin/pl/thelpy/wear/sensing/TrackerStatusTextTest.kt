package pl.thelpy.wear.sensing

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** W-010: the status line of each tracker problem; SDK_POLICY_ERROR asks for the developer mode. */
@RunWith(AndroidJUnit4::class)
internal class TrackerStatusTextTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun text(problem: TrackerProblem): String = context.getString(problem.statusText())

    @Test
    fun sdkPolicyErrorAsksForTheDeveloperMode() {
        assertEquals("Włącz tryb dewelopera Health Sensor Service", text(TrackerProblem.DEVELOPER_MODE))
    }

    @Test
    fun everyProblemHasItsOwnCalmLine() {
        val lines = TrackerProblem.entries.map(::text)

        assertEquals(TrackerProblem.entries.size, lines.toSet().size)
        lines.forEach { line ->
            listOf("stres", "błąd", "!").forEach { word -> assertEquals(line, false, line.contains(word, true)) }
        }
    }
}
