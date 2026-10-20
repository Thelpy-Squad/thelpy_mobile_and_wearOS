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
    fun feelings_haveThreeRowsOfFiveUniqueKeys() {
        assertEquals(3, Feelings.rows.size)
        Feelings.rows.forEach { assertEquals(5, it.size) }
        assertEquals(15, Feelings.all.toSet().size)
        assertTrue(Feelings.all.all { key -> key.matches(Regex("[a-z]+")) })
    }

    @Test
    fun feelings_isKnown() {
        assertTrue(Feelings.isKnown(Feelings.UNEASE))
        assertFalse(Feelings.isKnown("niepokój"))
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
