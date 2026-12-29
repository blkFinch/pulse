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
