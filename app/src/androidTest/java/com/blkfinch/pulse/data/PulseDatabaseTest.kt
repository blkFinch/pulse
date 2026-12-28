package com.blkfinch.pulse.data

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PulseDatabaseTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val databaseName = "test-${UUID.randomUUID()}.db"
    private val clock = Clock.fixed(Instant.parse("2026-01-02T05:59:59.123Z"), ZoneOffset.UTC)
    private val chicago = ZoneId.of("America/Chicago")
    private lateinit var database: PulseDatabase

    @Before
    fun open() {
        database = PulseDatabase.open(context, databaseName, clock)
    }

    @After
    fun close() {
        database.close()
        context.deleteDatabase(databaseName)
    }

    @Test
    fun reopenKeepsStableSeedIdsPartialCheckInsAndReminderSettings() = runBlocking {
        var repository = PulseRepository(database, clock) { chicago }
        val types = repository.observeEventTypes().first()
        assertEquals(
            listOf(
                "6a65bf09-ba61-4cb4-bd0d-53889773171a" to "Meal",
                "44b2b91f-4e20-4acc-b45e-80ed0593d616" to "Gym / workout",
                "b5493210-963b-4d43-81d2-f7a3f8595b36" to "Ejaculation",
                "0fe5561d-de5d-4aed-b3ab-a9112e2f53d9" to "Caffeine",
                "8a3a089c-1480-4812-b4af-c2183235257d" to "Nap",
                "302a41ce-24ac-46c8-80bd-68cfaa1d7b91" to "Meditation",
            ),
            types.map { it.id to it.displayName },
        )
        assertEquals(ReminderSettings(), repository.observeReminderSettings().first())
        val settings = ReminderSettings(
            enabled = false,
            times = listOf(LocalTime.of(18, 15), LocalTime.of(9, 0)),
            days = setOf(DayOfWeek.MONDAY, DayOfWeek.SUNDAY),
            quietHours = QuietHours(LocalTime.of(21, 0), LocalTime.of(8, 0)),
        )
        repository.saveReminderSettings(settings)
        val checkIn = repository.saveCheckIn(mood = 4, energy = null, libido = null)
        val day = LocalDate.parse("2026-01-01")
        assertEquals(day, checkIn.observation.localDate)
        database.openHelper.writableDatabase.execSQL(
            "UPDATE event_types SET display_name = 'Lunch', archived = 1, active_name_key = NULL WHERE id = ?",
            arrayOf(types.first().id),
        )

        database.close()
        open()
        repository = PulseRepository(database, clock) { chicago }
        assertEquals(listOf(checkIn), repository.observeCheckIns(day).first())
        assertEquals(
            listOf(types.first().copy(displayName = "Lunch", archived = true, activeNameKey = null)) + types.drop(1),
            repository.observeEventTypes().first(),
        )
        assertEquals(settings, repository.observeReminderSettings().first())
    }

    @Test
    fun sqliteRejectsInvalidRatingsDuplicateActiveKeysAndBadEventReferences() = runBlocking {
        val repository = PulseRepository(database, clock) { chicago }
        val type = repository.observeEventTypes().first().first()
        val checkIn = repository.saveCheckIn(mood = 4, energy = null, libido = null)
        val checkIns = database.pulseDao()
        for (mood in listOf(null, 0, 6)) {
            assertThrows(SQLiteConstraintException::class.java) {
                runBlocking { checkIns.insertCheckIn(checkIn.copy(id = UUID.randomUUID().toString(), mood = mood)) }
            }
        }
        val sql = database.openHelper.writableDatabase
        assertThrows(SQLiteConstraintException::class.java) {
            sql.execSQL("UPDATE checkins SET mood = NULL WHERE id = ?", arrayOf(checkIn.id))
        }
        assertThrows(SQLiteConstraintException::class.java) {
            sql.execSQL(
                """
                INSERT INTO event_types (id, display_name, sort_order, archived, active_name_key,
                    created_at_utc, updated_at_utc)
                SELECT ?, ?, 100, 0, ?, created_at_utc, updated_at_utc FROM event_types WHERE id = ?
                """.trimIndent(),
                arrayOf(UUID.randomUUID().toString(), " MEAL ", activeEventTypeKey(" MEAL "), type.id),
            )
        }
        assertThrows(SQLiteConstraintException::class.java) {
            runBlocking { repository.logEvent(UUID.randomUUID().toString()) }
        }
        val event = repository.logEvent(type.id)
        assertEquals(listOf(event), repository.observeEvents(event.observation.localDate).first())
        assertThrows(SQLiteConstraintException::class.java) {
            sql.execSQL("DELETE FROM event_types WHERE id = ?", arrayOf(type.id))
        }
        assertEquals(listOf(checkIn), repository.observeCheckIns(checkIn.observation.localDate).first())
    }

    @Test
    fun logEventRejectsArchivedTypeAndKeepsPriorOccurrenceReadable() = runBlocking {
        val repository = PulseRepository(database, clock) { chicago }
        val type = repository.observeEventTypes().first().first()
        val first = repository.logEvent(type.id)
        database.openHelper.writableDatabase.execSQL(
            "UPDATE event_types SET archived = 1, active_name_key = NULL WHERE id = ?",
            arrayOf(type.id),
        )

        assertThrows(IllegalStateException::class.java) {
            runBlocking { repository.logEvent(type.id) }
        }
        assertEquals(listOf(first), repository.observeEvents(first.observation.localDate).first())
    }

    @Test
    fun editingAfterTravelMovesRecordedDayAndRetainsOriginalZone() = runBlocking {
        var currentZone = chicago
        val repository = PulseRepository(database, clock) { currentZone }
        val first = repository.saveCheckIn(mood = 4, energy = null, libido = null)
        currentZone = ZoneId.of("America/Los_Angeles")

        repository.editCheckInTime(first.id, LocalDateTime.parse("2026-01-02T00:15:00"))

        assertEquals(emptyList<CheckInEntity>(), repository.observeCheckIns(first.observation.localDate).first())
        val moved = repository.observeCheckIns(LocalDate.parse("2026-01-02")).first().single()
        assertEquals(first.id, moved.id)
        assertEquals(first.createdAt, moved.createdAt)
        assertEquals(chicago.id, moved.observation.zoneId)
        assertEquals(Instant.parse("2026-01-02T06:15:00Z"), moved.observation.instant)
    }
}
