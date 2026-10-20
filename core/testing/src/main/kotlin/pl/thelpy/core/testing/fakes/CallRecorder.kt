package pl.thelpy.core.testing.fakes

/*
 * Base package for hand-written fakes of our own interfaces (CLAUDE.md "Testing": no mocking libraries for them).
 * Convention: `FakeXxx` implements `Xxx`, keeps state in memory, exposes it for assertions, and records calls with a
 * [CallRecorder] when a test needs to verify interactions. Fakes are added by the task that introduces the interface.
 */

/** Thread-safe record of the arguments a fake was called with. */
public class CallRecorder<T> {
    private val recorded = mutableListOf<T>()

    public val calls: List<T>
        get() = synchronized(recorded) { recorded.toList() }

    public val count: Int
        get() = synchronized(recorded) { recorded.size }

    public fun record(call: T) {
        synchronized(recorded) { recorded += call }
    }

    public fun clear() {
        synchronized(recorded) { recorded.clear() }
    }
}
