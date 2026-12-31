package com.blkfinch.pulse.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

@Dao
internal interface PulseDao {
    @Query("SELECT * FROM checkins WHERE local_date = :day ORDER BY observed_at_utc, id")
    fun observeCheckIns(day: LocalDate): Flow<List<CheckInEntity>>

    @Query("SELECT * FROM events WHERE local_date = :day ORDER BY observed_at_utc, id")
    fun observeEvents(day: LocalDate): Flow<List<EventEntity>>

    @Query(
        "SELECT * FROM checkins WHERE local_date BETWEEN :start AND :end " +
            "ORDER BY local_date, observed_at_utc, id",
    )
    fun observeCheckInsInRange(start: LocalDate, end: LocalDate): Flow<List<CheckInEntity>>

    @Query(
        "SELECT * FROM events WHERE local_date BETWEEN :start AND :end " +
            "ORDER BY local_date, observed_at_utc, id",
    )
    fun observeEventsInRange(start: LocalDate, end: LocalDate): Flow<List<EventEntity>>

    @Query("SELECT * FROM event_types ORDER BY sort_order, id")
    fun observeEventTypes(): Flow<List<EventTypeEntity>>

    @Query("SELECT * FROM settings WHERE id = ${SettingsEntity.ID}")
    fun observeSettings(): Flow<SettingsEntity>

    @Query("SELECT * FROM metric_definitions")
    fun observeMetricDefinitions(): Flow<List<MetricDefinitionEntity>>

    @Query("SELECT * FROM checkins WHERE id = :id")
    suspend fun checkIn(id: String): CheckInEntity?

    @Query("SELECT * FROM events WHERE id = :id")
    suspend fun event(id: String): EventEntity?

    @Query("SELECT * FROM event_types WHERE id = :id")
    suspend fun eventType(id: String): EventTypeEntity?

    @Query("SELECT * FROM event_types WHERE active_name_key = :key LIMIT 1")
    suspend fun activeEventType(key: String): EventTypeEntity?

    @Query("SELECT * FROM event_types WHERE archived = 0 ORDER BY sort_order, id")
    suspend fun activeEventTypes(): List<EventTypeEntity>

    @Query("SELECT * FROM event_types ORDER BY sort_order, id")
    suspend fun eventTypes(): List<EventTypeEntity>

    @Query("SELECT * FROM checkins ORDER BY observed_at_utc, id")
    suspend fun allCheckIns(): List<CheckInEntity>

    @Query("SELECT * FROM events ORDER BY observed_at_utc, id")
    suspend fun allEvents(): List<EventEntity>

    @Query("SELECT * FROM event_types ORDER BY sort_order, id")
    suspend fun allEventTypes(): List<EventTypeEntity>

    @Query("SELECT * FROM settings WHERE id = ${SettingsEntity.ID}")
    suspend fun settings(): SettingsEntity

    @Query("SELECT * FROM metric_definitions")
    suspend fun metricDefinitions(): List<MetricDefinitionEntity>

    @Query("SELECT * FROM metric_definitions WHERE metric_id = :metricId")
    suspend fun metricDefinition(metricId: String): MetricDefinitionEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM checkins WHERE mood IS NOT NULL)")
    suspend fun hasMoodObservation(): Boolean

    @Query("SELECT EXISTS(SELECT 1 FROM checkins WHERE energy IS NOT NULL)")
    suspend fun hasEnergyObservation(): Boolean

    @Query("SELECT EXISTS(SELECT 1 FROM checkins WHERE libido IS NOT NULL)")
    suspend fun hasLibidoObservation(): Boolean

    @Insert
    suspend fun insertEventType(eventType: EventTypeEntity)

    @Update
    suspend fun updateEventType(eventType: EventTypeEntity)

    @Query("DELETE FROM events WHERE id = :id")
    suspend fun deleteEvent(id: String): Int

    @Query("DELETE FROM checkins WHERE id = :id")
    suspend fun deleteCheckIn(id: String): Int

    @Insert
    suspend fun insertCheckIn(checkIn: CheckInEntity)

    @Insert
    suspend fun insertEvent(event: EventEntity)

    @Update
    suspend fun updateCheckIn(checkIn: CheckInEntity)

    @Update
    suspend fun updateEvent(event: EventEntity)

    @Update
    suspend fun updateSettings(settings: SettingsEntity): Int

    @Query(
        "UPDATE metric_definitions SET display_name = :displayName, name_key = :nameKey, " +
            "score_1 = :score1, score_2 = :score2, score_3 = :score3, score_4 = :score4, " +
            "score_5 = :score5 WHERE metric_id = :metricId",
    )
    suspend fun updateMetricDefinition(
        metricId: String,
        displayName: String,
        nameKey: String,
        score1: String,
        score2: String,
        score3: String,
        score4: String,
        score5: String,
    ): Int
}
