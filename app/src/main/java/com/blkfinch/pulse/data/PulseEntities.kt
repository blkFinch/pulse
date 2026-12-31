package com.blkfinch.pulse.data

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Ignore
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import com.blkfinch.pulse.domain.Metric
import com.blkfinch.pulse.domain.MetricDefinition
import com.blkfinch.pulse.domain.ObservationTime
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder

data class RecordedObservation(
    @ColumnInfo(name = "observed_at_utc") val instant: Instant,
    @ColumnInfo(name = "local_date") val localDate: LocalDate,
    @ColumnInfo(name = "local_time") val localTime: LocalTime,
    @ColumnInfo(name = "timezone_id") val zoneId: String,
    @ColumnInfo(name = "utc_offset_minutes") val offsetMinutes: Int,
) {
    @Ignore
    constructor(time: ObservationTime) : this(
        time.instant,
        time.local.toLocalDate(),
        time.local.toLocalTime(),
        time.zone.id,
        time.offset.totalSeconds / 60,
    )
}

@Entity(
    tableName = "checkins",
    indices = [
        Index(value = ["local_date"]),
        Index(value = ["local_date", "observed_at_utc"]),
    ],
)
data class CheckInEntity(
    @PrimaryKey val id: String,
    @Embedded val observation: RecordedObservation,
    val mood: Int?,
    val energy: Int?,
    val libido: Int?,
    @ColumnInfo(name = "created_at_utc") val createdAt: Instant,
    @ColumnInfo(name = "updated_at_utc") val updatedAt: Instant,
)

@Entity(
    tableName = "metric_definitions",
    indices = [Index(value = ["name_key"], unique = true)],
)
internal data class MetricDefinitionEntity(
    @PrimaryKey @ColumnInfo(name = "metric_id") val metricId: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    @ColumnInfo(name = "name_key") val nameKey: String,
    @ColumnInfo(name = "score_1") val score1: String,
    @ColumnInfo(name = "score_2") val score2: String,
    @ColumnInfo(name = "score_3") val score3: String,
    @ColumnInfo(name = "score_4") val score4: String,
    @ColumnInfo(name = "score_5") val score5: String,
)

internal fun MetricDefinitionEntity.toDefinition(metric: Metric): MetricDefinition =
    MetricDefinition(
        metric = metric,
        name = displayName,
        descriptors = listOf(score1, score2, score3, score4, score5),
    )

@Entity(tableName = "event_types", indices = [Index(value = ["active_name_key"], unique = true)])
data class EventTypeEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    @ColumnInfo(name = "sort_order") val sortOrder: Int,
    @ColumnInfo(defaultValue = "0") val archived: Boolean,
    @ColumnInfo(name = "active_name_key") val activeNameKey: String?,
    @ColumnInfo(name = "created_at_utc") val createdAt: Instant,
    @ColumnInfo(name = "updated_at_utc") val updatedAt: Instant,
)

@Entity(
    tableName = "events",
    foreignKeys = [
        ForeignKey(
            entity = EventTypeEntity::class,
            parentColumns = ["id"],
            childColumns = ["event_type_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["local_date"]),
        Index(name = "events_by_type_and_date", value = ["event_type_id", "local_date"]),
    ],
)
data class EventEntity(
    @PrimaryKey val id: String,
    @Embedded val observation: RecordedObservation,
    @ColumnInfo(name = "event_type_id") val eventTypeId: String,
    @ColumnInfo(name = "metadata_json") val metadataJson: String?,
    @ColumnInfo(name = "created_at_utc") val createdAt: Instant,
    @ColumnInfo(name = "updated_at_utc") val updatedAt: Instant,
)

@Entity(tableName = "settings")
internal data class SettingsEntity(
    @PrimaryKey val id: Int,
    @ColumnInfo(name = "reminders_enabled") val remindersEnabled: Boolean,
    @ColumnInfo(name = "reminder_times") val reminderTimes: List<LocalTime>,
    @ColumnInfo(name = "reminder_days") val reminderDays: Set<DayOfWeek>,
    @Embedded(prefix = "quiet_") val quietHours: QuietHours?,
) {
    @Ignore
    constructor(settings: ReminderSettings) : this(
        ID,
        settings.enabled,
        settings.times,
        settings.days,
        settings.quietHours,
    )

    fun toReminderSettings() = ReminderSettings(remindersEnabled, reminderTimes, reminderDays, quietHours)

    companion object {
        const val ID = 1
    }
}

data class QuietHours(val start: LocalTime, val end: LocalTime)

data class ReminderSettings(
    val enabled: Boolean = true,
    val times: List<LocalTime> = listOf(9, 12, 15, 18, 21).map { LocalTime.of(it, 0) },
    val days: Set<DayOfWeek> = DayOfWeek.entries.toSet(),
    val quietHours: QuietHours? = null,
) {
    init {
        require(times.distinct().size == times.size) { "Reminder times must be distinct." }
        val quietBoundaries = listOfNotNull(quietHours?.start, quietHours?.end)
        require((times + quietBoundaries).all { it.second == 0 && it.nano == 0 }) {
            "Reminder times and quiet hours use minute precision."
        }
        require(quietHours == null || quietHours.start != quietHours.end) {
            "Quiet hours need different start and end times."
        }
    }
}

internal class StoredValueConverters {
    @TypeConverter fun encodeInstant(value: Instant): String = instantFormat.format(value)

    @TypeConverter fun decodeInstant(value: String): Instant = Instant.parse(value)

    @TypeConverter fun encodeDate(value: LocalDate): String = value.toString()

    @TypeConverter fun decodeDate(value: String): LocalDate = LocalDate.parse(value)

    @TypeConverter fun encodeTime(value: LocalTime): String = value.format(timeFormat)

    @TypeConverter fun decodeTime(value: String): LocalTime = LocalTime.parse(value)

    @TypeConverter fun encodeTimes(value: List<LocalTime>): String = value.joinToString(",") { it.toString() }

    @TypeConverter fun decodeTimes(value: String): List<LocalTime> =
        if (value.isEmpty()) emptyList() else value.split(',').map(LocalTime::parse)

    @TypeConverter fun encodeDays(value: Set<DayOfWeek>): Int =
        value.sumOf { 1 shl (it.value - 1) }

    @TypeConverter fun decodeDays(value: Int): Set<DayOfWeek> =
        DayOfWeek.entries.filter { value and (1 shl (it.value - 1)) != 0 }.toSet()

    private companion object {
        // Fixed millisecond width keeps UTC timestamp text ordered by instant.
        val instantFormat: DateTimeFormatter = DateTimeFormatterBuilder().appendInstant(3).toFormatter()
        val timeFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
    }
}
