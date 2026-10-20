package pl.thelpy.core.database

import androidx.room.TypeConverter
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/**
 * Column encodings. Instants are epoch milliseconds (range queries and retention compare numbers); dates are ISO
 * `yyyy-MM-dd` and times ISO `HH:mm[:ss]` (both sort lexicographically in calendar order); day sets are ISO day
 * names joined by commas in week order. Enums use Room's built-in name mapping.
 */
internal class ThelpyConverters {
    @TypeConverter
    fun instantToMillis(value: Instant?): Long? = value?.toEpochMilli()

    @TypeConverter
    fun millisToInstant(value: Long?): Instant? = value?.let(Instant::ofEpochMilli)

    @TypeConverter
    fun dateToString(value: LocalDate?): String? = value?.toString()

    @TypeConverter
    fun stringToDate(value: String?): LocalDate? = value?.let(LocalDate::parse)

    @TypeConverter
    fun timeToString(value: LocalTime?): String? = value?.toString()

    @TypeConverter
    fun stringToTime(value: String?): LocalTime? = value?.let(LocalTime::parse)

    @TypeConverter
    fun daysToString(value: Set<DayOfWeek>): String = value.sorted().joinToString(",") { it.name }

    @TypeConverter
    fun stringToDays(value: String): Set<DayOfWeek> =
        if (value.isEmpty()) emptySet() else value.split(',').mapTo(sortedSetOf()) { DayOfWeek.valueOf(it) }
}
