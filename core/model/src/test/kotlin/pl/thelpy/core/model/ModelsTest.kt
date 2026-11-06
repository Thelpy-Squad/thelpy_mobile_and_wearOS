package pl.thelpy.core.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Instant
import java.time.LocalDate

class ModelsTest {
    @Test
    fun feelings_areTenPleasantAndTenDifficult_inRowsOfFive() {
        // D-095: two pleasant rows, then two difficult rows.
        assertEquals(10, Feelings.pleasant.toSet().size)
        assertEquals(10, Feelings.difficult.toSet().size)
        assertTrue(Feelings.pleasant.none { it in Feelings.difficult })
        assertEquals(4, Feelings.rows.size)
        Feelings.rows.forEach { assertEquals(5, it.size) }
        assertEquals(Feelings.pleasant + Feelings.difficult, Feelings.rows.flatten())
        assertEquals(20, Feelings.all.toSet().size)
        assertTrue(Feelings.known.all { key -> key.matches(Regex("[a-z]+")) })
    }

    @Test
    fun feelings_isKnown_includesRetiredKeys() {
        assertTrue(Feelings.isKnown(Feelings.UNEASE))
        assertTrue(Feelings.isKnown(Feelings.INDIFFERENCE))
        assertFalse(Feelings.INDIFFERENCE in Feelings.all)
        assertFalse(Feelings.isKnown("niepokój"))
        assertTrue(Feelings.isPleasant(Feelings.HOPE))
        assertFalse(Feelings.isPleasant(Feelings.GUILT))
    }

    @Test
    fun rating_acceptsFacesOneToFive() {
        Rating.FACE_RANGE.forEach { face -> Rating(LocalDate.of(2026, 3, 2), face, emptySet()) }
    }

    @Test
    fun rating_rejectsFacesOutsideRange() {
        assertThrows<IllegalArgumentException> { Rating(LocalDate.of(2026, 3, 2), 0, emptySet()) }
        assertThrows<IllegalArgumentException> { Rating(LocalDate.of(2026, 3, 2), 6, emptySet()) }
    }

    @Test
    fun session_endsAt_addsDuration() {
        val session = Session(id = "s1", startsAt = Instant.parse("2026-03-05T16:00:00Z"), durationMinutes = 50)

        assertEquals(Instant.parse("2026-03-05T16:50:00Z"), session.endsAt)
    }

    @Test
    fun watchPaths_shareThePrefix() {
        assertEquals("/thelpy/sensor-batch", WatchPaths.SENSOR_BATCH)
        assertEquals("/thelpy/moment-mark", WatchPaths.MOMENT_MARK)
        assertEquals("/thelpy/ack", WatchPaths.ACK)
    }
}
