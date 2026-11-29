package pl.thelpy.app.debug

import pl.thelpy.core.model.RawWatchFile
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToLong

// "Dane z zegarka" of the debug menu (arousal test): the raw watch files on the phone, grouped into deliveries. Pure
// functions over metadata (ids, times, sizes): nothing here reads a file or a sensor value.

/** A new delivery starts when the gap between two consecutive arrivals is more than this. */
internal val DELIVERY_GAP: Duration = Duration.ofSeconds(30)

/** Deliveries shown, newest first. */
internal const val MAX_DELIVERIES = 20

/** Rows read for the grouping: 20 deliveries of at most 60 files each (one per watch flush), plus margin. */
internal const val LATEST_FILES_LIMIT = 1500

private const val BYTES_PER_KB = 1024.0
private const val BYTES_PER_MB = 1_048_576.0
private const val TENTHS = 10.0

/** Megabytes below this (in tenths, after rounding) keep one decimal: 9.9 MB, but 9.96 MB is "10 MB". */
private const val MB_TENTHS_WITH_DECIMAL_BELOW = 100L

private val POLISH: Locale = Locale.forLanguageTag("pl-PL")
private val DAY_MONTH: DateTimeFormatter = DateTimeFormatter.ofPattern("d.MM", POLISH)
private val HOUR_MINUTE: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", POLISH)

/** One delivery: files received together. */
internal data class WatchDelivery(
    /** Newest receivedAt in the group. */
    val arrivedAt: Instant,
    val fileCount: Int,
    /** Min windowStart. */
    val firstWindow: Instant,
    /** Max windowStart. */
    val lastWindow: Instant,
    /** Sum of the file sizes. */
    val bytes: Long,
)

/**
 * Groups [files] (newest first, as from observeLatestRawFiles; sorted here anyway) into deliveries: a new delivery
 * starts when the gap between two consecutive receivedAt values is more than [gap]. Returns at most [max] deliveries,
 * newest first. When [truncated] is true (the query hit its limit) and there is more than one delivery, the oldest one
 * may be incomplete and is dropped; a single delivery is kept, since it may be one long burst.
 */
internal fun groupDeliveries(
    files: List<RawWatchFile>,
    truncated: Boolean,
    gap: Duration = DELIVERY_GAP,
    max: Int = MAX_DELIVERIES,
): List<WatchDelivery> {
    val groups = mutableListOf<MutableList<RawWatchFile>>()
    for (file in files.sortedByDescending { it.receivedAt }) {
        val current = groups.lastOrNull()
        // The group's last file is its oldest so far, the one the next (older) file is compared with.
        if (current != null && Duration.between(file.receivedAt, current.last().receivedAt) <= gap) {
            current.add(file)
        } else {
            groups.add(mutableListOf(file))
        }
    }
    if (truncated && groups.size > 1) groups.removeAt(groups.lastIndex)
    return groups.take(max).map { it.toDelivery() }
}

private fun List<RawWatchFile>.toDelivery(): WatchDelivery =
    WatchDelivery(
        arrivedAt = maxOf { it.receivedAt },
        fileCount = size,
        firstWindow = minOf { it.windowStart },
        lastWindow = maxOf { it.windowStart },
        bytes = sumOf { it.bytes },
    )

/** Size in whole kilobytes: "731 KB". */
internal fun formatKb(bytes: Long): String = "${(bytes / BYTES_PER_KB).roundToLong()} KB"

/**
 * Size in megabytes with a Polish decimal comma: "3,4 MB" below 10, "109 MB" from 10 up. The choice is made on the
 * value rounded to tenths, so 9.96 MB reads "10 MB" rather than "10,0 MB".
 */
internal fun formatMb(bytes: Long): String {
    val mb = bytes / BYTES_PER_MB
    return if ((mb * TENTHS).roundToLong() < MB_TENTHS_WITH_DECIMAL_BELOW) {
        String.format(POLISH, "%.1f MB", mb)
    } else {
        "${mb.roundToLong()} MB"
    }
}

/**
 * A time in [zone] formatted by [pattern] (`HH:mm`, `HH:mm:ss`) when it is on [today], and `d.MM` plus the same time
 * on any other day, so yesterday's delivery is not read as today's.
 */
internal fun formatArrival(
    instant: Instant,
    today: LocalDate,
    zone: ZoneId,
    pattern: String,
): String = timeOn(instant.atZone(zone), today, DateTimeFormatter.ofPattern(pattern, POLISH))

/**
 * The windows of a delivery in [zone]: "13:54–13:58" (en dash), or one time when [first] and [last] are the same
 * instant. A window on another day than [today] gets the `d.MM` prefix, and so does the last one when it is on another
 * day than the first: "26.11 18:00–27.11 13:59", or "26.11 13:54–13:58" when both are yesterday's.
 */
internal fun formatWindows(
    first: Instant,
    last: Instant,
    today: LocalDate,
    zone: ZoneId,
): String {
    val from = first.atZone(zone)
    if (first == last) return timeOn(from, today, HOUR_MINUTE)
    val to = last.atZone(zone)
    val toText =
        if (to.toLocalDate() == from.toLocalDate()) {
            to.format(HOUR_MINUTE)
        } else {
            "${to.format(DAY_MONTH)} ${to.format(HOUR_MINUTE)}"
        }
    return "${timeOn(from, today, HOUR_MINUTE)}–$toText"
}

/** [local] formatted by [time], with `d.MM ` in front when it is not on [today]. */
private fun timeOn(
    local: ZonedDateTime,
    today: LocalDate,
    time: DateTimeFormatter,
): String {
    val text = local.format(time)
    return if (local.toLocalDate() == today) text else "${local.format(DAY_MONTH)} $text"
}
