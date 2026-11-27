package pl.thelpy.core.network.events

import org.junit.Assert.assertEquals
import org.junit.Test

class SseParserTest {
    private val events = mutableListOf<Pair<String?, String>>()
    private val parser = SseParser { name, data -> events += name to data }

    private fun feed(vararg lines: String) = lines.forEach(parser::line)

    @Test
    fun anEmptyLineDispatchesTheEvent() {
        feed("event:CONFIG_UPDATED", "data:{\"a\":1}", "")

        assertEquals(listOf("CONFIG_UPDATED" to "{\"a\":1}"), events)
    }

    @Test
    fun commentsAndUnknownFieldsAreIgnored() {
        feed(":ping", "", "id:7", "retry:1000", "event: TASKS_UPDATED", "data: x", "")

        assertEquals(listOf("TASKS_UPDATED" to "x"), events)
    }

    @Test
    fun dataLinesAreJoinedAndEventsWithoutDataDropped() {
        feed("event:A", "", "data:one", "data:two", "")

        assertEquals(listOf<Pair<String?, String>>(null to "one\ntwo"), events)
    }

    @Test
    fun theNameDoesNotLeakIntoTheNextEvent() {
        feed("event:A", "data:1", "", "data:2", "")

        assertEquals(listOf("A" to "1", null to "2"), events)
    }
}
