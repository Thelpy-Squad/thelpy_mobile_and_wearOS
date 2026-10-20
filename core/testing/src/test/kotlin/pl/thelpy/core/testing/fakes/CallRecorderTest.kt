package pl.thelpy.core.testing.fakes

import org.junit.Assert.assertEquals
import org.junit.Test

class CallRecorderTest {
    @Test
    fun recordsInOrder_andClears() {
        val recorder = CallRecorder<String>()

        recorder.record("a")
        recorder.record("b")

        assertEquals(listOf("a", "b"), recorder.calls)
        assertEquals(2, recorder.count)
        recorder.clear()
        assertEquals(emptyList<String>(), recorder.calls)
    }
}
