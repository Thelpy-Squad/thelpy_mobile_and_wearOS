package pl.thelpy.core.network.events

/**
 * Line-by-line Server-Sent Events parser (the subset `/patient/events` uses): `event:` and `data:` fields, comments
 * (`:ping`) ignored, an empty line dispatches the event. Several `data:` lines are joined with `\n`; an event without
 * data is dropped (WHATWG SSE).
 */
internal class SseParser(
    private val onEvent: (name: String?, data: String) -> Unit,
) {
    private var name: String? = null
    private val data = StringBuilder()
    private var hasData = false

    fun line(line: String) {
        when {
            line.isEmpty() -> {
                dispatch()
            }

            line.startsWith(':') -> {
                Unit
            }

            else -> {
                field(
                    line.substringBefore(':'),
                    line.substringAfter(':', missingDelimiterValue = "").removePrefix(" "),
                )
            }
        }
    }

    private fun field(
        field: String,
        value: String,
    ) {
        when (field) {
            "event" -> {
                name = value
            }

            "data" -> {
                if (hasData) data.append('\n')
                data.append(value)
                hasData = true
            }

            else -> {
                Unit
            }
        }
    }

    private fun dispatch() {
        if (hasData) onEvent(name, data.toString())
        name = null
        data.clear()
        hasData = false
    }
}
