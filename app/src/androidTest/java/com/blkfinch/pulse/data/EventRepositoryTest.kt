package com.blkfinch.pulse.data

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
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
class EventRepositoryTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val databaseName = "events-${UUID.randomUUID()}.db"
    private val clock = Clock.fixed(Instant.parse("2026-01-02T05:59:59.123Z"), ZoneOffset.UTC)
    private val chicago = ZoneId.of("America/Chicago")
    private lateinit var database: PulseDatabase
    private lateinit var repository: PulseRepository

    @Before
    fun open() {
        database = PulseDatabase.open(context, databaseName, clock)
        repository = PulseRepository(database, clock) { chicago }
    }

    @After
    fun close() {
        database.close()
        context.deleteDatabase(databaseName)
    }

    @Test
    fun eventTypesRejectBlankAndDuplicateNamesAndKeepStableHistoryWhenArchived() = runBlocking {
        val types = repository.observeEventTypes().first()
        val meal = types.first()
        assertThrows(EventTypeNameException::class.java) { runBlocking { repository.createEventType("  ") } }
        assertThrows(EventTypeNameException::class.java) { runBlocking { repository.createEventType(" meal ") } }
        assertThrows(EventTypeNameException::class.java) { runBlocking { repository.renameEventType(types[1].id, " MEAL ") } }

        val occurrence = repository.logEvent(meal.id)
        val renamed = repository.renameEventType(meal.id, "Lunch")
        assertEquals(meal.id, renamed.id)
        assertEquals("Lunch", renamed.displayName)
        val archived = repository.setEventTypeArchived(meal.id, true)
        assertEquals(meal.id, archived.id)
        assertEquals(listOf(occurrence), repository.observeEvents(occurrence.observation.localDate).first())
        assertThrows(IllegalStateException::class.java) { runBlocking { repository.logEvent(meal.id) } }

        val replacement = repository.createEventType(" lunch ")
        assertThrows(EventTypeNameException::class.java) {
            runBlocking { repository.setEventTypeArchived(meal.id, false) }
        }
        assertThrows(SQLiteConstraintException::class.java) {
            database.openHelper.writableDatabase.execSQL("DELETE FROM event_types WHERE id = ?", arrayOf<Any>(meal.id))
        }
        repository.setEventTypeArchived(replacement.id, true)
        val restored = repository.setEventTypeArchived(meal.id, false)
        assertEquals(meal.id, restored.id)
        assertEquals("lunch", restored.activeNameKey)
        assertEquals(occurrence.id, repository.observeEvents(occurrence.observation.localDate).first().single().id)
    }

    @Test
    fun everyDefaultCanBeRenamedArchivedAndReactivatedById() = runBlocking {
        for ((id, name) in DefaultEventTypes.definitions) {
            val renamed = repository.renameEventType(id, "$name test")
            assertEquals(id, renamed.id)
            assertEquals(id, repository.setEventTypeArchived(id, true).id)
            assertEquals(renamed.displayName, repository.setEventTypeArchived(id, false).displayName)
        }
        assertEquals(
            DefaultEventTypes.definitions.map { it.first },
            repository.observeEventTypes().first().map { it.id },
        )
    }

    @Test
    fun eventTypesCanBeCreatedAndReorderedAmongActiveTypes() = runBlocking {
        val initial = repository.observeEventTypes().first()
        val custom = repository.createEventType("LBRP")
        assertEquals(initial.size, custom.sortOrder)
        val before = repository.observeEventTypes().first().filterNot(EventTypeEntity::archived).map(EventTypeEntity::id)
        repository.moveEventType(custom.id, -1)
        val after = repository.observeEventTypes().first().filterNot(EventTypeEntity::archived).map(EventTypeEntity::id)
        assertEquals(before.last(), after.last())
        assertEquals(custom.id, after[after.lastIndex - 1])
        repository.moveEventType(custom.id, 1)
        assertEquals(before, repository.observeEventTypes().first().filterNot(EventTypeEntity::archived).map(EventTypeEntity::id))
    }

    @Test
    fun eventAndCheckInDeletesAreIdempotentAndCheckInEditsKeepMissingRatingsAndRecordedTime() = runBlocking {
        val type = repository.observeEventTypes().first().first()
        val event = repository.logEvent(type.id)
        repository.deleteEvent(event.id)
        repository.deleteEvent(event.id)
        assertEquals(emptyList<EventEntity>(), repository.observeEvents(event.observation.localDate).first())

        val original = repository.saveCheckIn(mood = 4, energy = null, libido = null)
        repository.editCheckIn(original.id, mood = 5, energy = null, libido = 2)
        val rated = repository.observeCheckIns(original.observation.localDate).first().single()
        assertEquals(original.id, rated.id)
        assertEquals(original.observation, rated.observation)
        assertEquals(original.createdAt, rated.createdAt)
        assertEquals(5, rated.mood)
        assertEquals(null, rated.energy)
        assertEquals(2, rated.libido)

        repository.editCheckIn(
            original.id,
            mood = 5,
            energy = null,
            libido = null,
            local = LocalDateTime.parse("2026-01-02T00:15:00"),
        )
        assertEquals(emptyList<CheckInEntity>(), repository.observeCheckIns(original.observation.localDate).first())
        val moved = repository.observeCheckIns(LocalDate.parse("2026-01-02")).first().single()
        assertEquals(original.id, moved.id)
        assertEquals(5, moved.mood)
        assertEquals(null, moved.energy)
        assertEquals(null, moved.libido)
        assertEquals(chicago.id, moved.observation.zoneId)
        assertEquals(Instant.parse("2026-01-02T06:15:00Z"), moved.observation.instant)
        assertEquals(original.updatedAt, moved.updatedAt)

        repository.deleteCheckIn(original.id)
        repository.deleteCheckIn(original.id)
        assertEquals(emptyList<CheckInEntity>(), repository.observeCheckIns(LocalDate.parse("2026-01-02")).first())
    }
}
