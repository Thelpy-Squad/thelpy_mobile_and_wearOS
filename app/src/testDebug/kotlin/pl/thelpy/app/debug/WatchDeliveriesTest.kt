package pl.thelpy.app.debug

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.model.RawWatchFile
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

class WatchDeliveriesTest {
    private val t0: Instant = Instant.parse("2026-03-05T12:00:00Z")

    /** A file received [received] seconds after [t0], with the watch window starting [window] seconds after it. */
    private fun file(
        id: String,
        received: Long,
        window: Long = received,
        bytes: Long = 100L,
    ): RawWatchFile =
        RawWatchFile(
            fileId = id,
            windowStart = t0.plusSeconds(window),
            receivedAt = t0.plusSeconds(received),
            sourceNode = "node",
            bytes = bytes,
            path = "/no/$id",
        )

    /** A Warsaw time on [day] of November 2026 (CET, +1), so the examples read as the menu shows them. */
    private fun warsaw(
        day: Int,
        hour: Int,
        minute: Int,
    ): Instant = LocalDateTime.of(2026, 11, day, hour, minute).atZone(WARSAW_ZONE).toInstant()

    /** Newest first: 81 s is 31 s after 50 s (a new delivery); 50, 20 and 0 are 30 s apart at most (one delivery). */
    private val two = listOf(file("a", 81), file("b", 50), file("c", 20), file("d", 0))

    @Test
    fun splitsWhenTheGapIsMoreThan30Seconds_andKeepsGapsOf30SecondsOrLessTogether() {
        val deliveries = groupDeliveries(two, truncated = false)

        assertEquals(2, deliveries.size)
        assertEquals(t0.plusSeconds(81), deliveries[0].arrivedAt)
        assertEquals(1, deliveries[0].fileCount)
        assertEquals(t0.plusSeconds(50), deliveries[1].arrivedAt)
        assertEquals(3, deliveries[1].fileCount)
    }

    @Test
    fun unsortedInputIsSortedNewestFirst() {
        val shuffled = listOf(file("c", 20), file("a", 81), file("d", 0), file("b", 50))

        assertEquals(groupDeliveries(two, truncated = false), groupDeliveries(shuffled, truncated = false))
    }

    @Test
    fun maxKeepsTheNewestDeliveries() {
        val isolated = (0L..4L).map { file("f$it", it * 100) }

        val deliveries = groupDeliveries(isolated, truncated = false, max = 3)

        assertEquals(listOf(400L, 300L, 200L), deliveries.map { it.arrivedAt.epochSecond - t0.epochSecond })
    }

    @Test
    fun truncatedDropsTheOldestDelivery() {
        val deliveries = groupDeliveries(two, truncated = true)

        assertEquals(listOf(t0.plusSeconds(81)), deliveries.map { it.arrivedAt })
    }

    @Test
    fun truncatedKeepsASingleLongDelivery() {
        // One burst of files 10 s apart is a single delivery; when the query was cut, it is still the only one.
        val burst = (0L..9L).map { file("b$it", it * 10) }

        val deliveries = groupDeliveries(burst, truncated = true)

        assertEquals(10, deliveries.single().fileCount)
    }

    @Test
    fun windowsAreTheMinAndMaxWindowStart() {
        val group = listOf(file("a", 110, window = 300), file("b", 100, window = 60), file("c", 120, window = 180))

        val delivery = groupDeliveries(group, truncated = false).single()

        assertEquals(t0.plusSeconds(120), delivery.arrivedAt)
        assertEquals(t0.plusSeconds(60), delivery.firstWindow)
        assertEquals(t0.plusSeconds(300), delivery.lastWindow)
    }

    @Test
    fun bytesAreSummed() {
        val group = listOf(file("a", 10, bytes = 100L), file("b", 20, bytes = 200L), file("c", 30, bytes = 300L))

        assertEquals(600L, groupDeliveries(group, truncated = false).single().bytes)
    }

    @Test
    fun emptyInputGivesNoDeliveries() {
        assertEquals(emptyList<WatchDelivery>(), groupDeliveries(emptyList(), truncated = false))
        assertEquals(emptyList<WatchDelivery>(), groupDeliveries(emptyList(), truncated = true))
    }

    @Test
    fun formatsKilobytesWhole() {
        assertEquals("731 KB", formatKb(731L * 1_024L))
    }

    @Test
    fun formatsMegabytesWithADecimalCommaBelowTen_andWhole_fromTen() {
        assertEquals("3,4 MB", formatMb((3.4 * 1_048_576).toLong()))
        assertEquals("109 MB", formatMb(114_294_784L))
    }

    @Test
    fun megabytesAreRoundedToTenthsBeforeChoosingTheForm() {
        assertEquals("9,9 MB", formatMb((9.94 * 1_048_576).toLong()))
        assertEquals("10 MB", formatMb((9.96 * 1_048_576).toLong()))
    }

    @Test
    fun arrivalIsTimeOnTheSameDayAndDateAndTimeOtherwise() {
        val arrival = Instant.parse("2026-03-05T12:59:12Z") // 13:59:12 in Warsaw

        assertEquals("13:59:12", formatArrival(arrival, LocalDate.of(2026, 3, 5), WARSAW_ZONE, "HH:mm:ss"))
        assertEquals("5.03 13:59:12", formatArrival(arrival, LocalDate.of(2026, 3, 6), WARSAW_ZONE, "HH:mm:ss"))
    }

    @Test
    fun arrivalOfYesterdayCarriesTheDate() {
        val today = LocalDate.of(2026, 11, 27)

        assertEquals("26.11 13:59", formatArrival(warsaw(26, 13, 59), today, WARSAW_ZONE, "HH:mm"))
        assertEquals("13:59", formatArrival(warsaw(27, 13, 59), today, WARSAW_ZONE, "HH:mm"))
    }

    @Test
    fun windowsOfTodayAreARangeOrOneTime() {
        val today = LocalDate.of(2026, 11, 27)

        assertEquals("13:54–13:58", formatWindows(warsaw(27, 13, 54), warsaw(27, 13, 58), today, WARSAW_ZONE))
        assertEquals("13:54", formatWindows(warsaw(27, 13, 54), warsaw(27, 13, 54), today, WARSAW_ZONE))
    }

    @Test
    fun windowsOfYesterdayCarryTheDateOnceWhenBothAreYesterdays() {
        val today = LocalDate.of(2026, 11, 27)

        assertEquals("26.11 13:54–13:58", formatWindows(warsaw(26, 13, 54), warsaw(26, 13, 58), today, WARSAW_ZONE))
        assertEquals("26.11 13:54", formatWindows(warsaw(26, 13, 54), warsaw(26, 13, 54), today, WARSAW_ZONE))
    }

    @Test
    fun windowsAcrossMidnightDateTheLastWindowAgainstTheFirst() {
        val today = LocalDate.of(2026, 11, 27)

        assertEquals(
            "26.11 18:00–27.11 13:59",
            formatWindows(warsaw(26, 18, 0), warsaw(27, 13, 59), today, WARSAW_ZONE),
        )
        assertEquals(
            "18:00–28.11 01:02",
            formatWindows(warsaw(27, 18, 0), warsaw(28, 1, 2), today, WARSAW_ZONE),
        )
    }
}
