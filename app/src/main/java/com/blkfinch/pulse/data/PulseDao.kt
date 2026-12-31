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
}
