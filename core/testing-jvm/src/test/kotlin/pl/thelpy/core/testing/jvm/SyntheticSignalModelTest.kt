package pl.thelpy.core.testing.jvm

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.Duration

class SyntheticSignalModelTest {
    @Test
    fun toBatch_keepsAllSamplesAndIsDeterministic() {
        val signal = syntheticSignal(Duration.ofMinutes(2), seed = 1)
        val batch = signal.toBatch("b1")
        assertEquals(
            signal.ibi.map { Triple(it.ts, it.ms, it.status) },
            batch.ibi.map { Triple(it.ts, it.ms, it.status) },
        )
        assertEquals(signal.eda.map { it.ts to it.value }, batch.eda.map { it.ts to it.value })
        assertEquals(signal.motion.map { it.ts to it.variance }, batch.motion.map { it.ts to it.variance })
        assertEquals(signal.end, batch.sentAt)
        assertEquals(batch, signal.toBatch("b1"))
    }
}
