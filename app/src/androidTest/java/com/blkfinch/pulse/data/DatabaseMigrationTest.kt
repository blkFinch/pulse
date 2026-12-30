package com.blkfinch.pulse.data

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseMigrationTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val databaseName = "migration-${UUID.randomUUID()}.db"
    private val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        PulseDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    @After
    fun cleanUp() {
        context.deleteDatabase(databaseName)
    }

    @Test
    fun migration1To2PreservesRowsAndAddsCompositeIndex() {
        val oldDatabase = helper.createDatabase(databaseName, 1)
        oldDatabase.execSQL(
            """INSERT INTO checkins (
                id, mood, energy, libido, created_at_utc, updated_at_utc,
                observed_at_utc, local_date, local_time, timezone_id, utc_offset_minutes
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""".trimIndent(),
            arrayOf<Any>(
                CHECKIN_ID, 4, 2, 5, CREATED_AT, UPDATED_AT, OBSERVED_AT,
                LOCAL_DATE, LOCAL_TIME, TIME_ZONE, OFFSET_MINUTES,
            ),
        )
        oldDatabase.execSQL(
            """INSERT INTO event_types (
                id, display_name, sort_order, archived, active_name_key, created_at_utc, updated_at_utc
            ) VALUES (?, ?, ?, ?, ?, ?, ?)""".trimIndent(),
            arrayOf<Any>(TYPE_ID, "Synthetic type", 17, 0, "synthetic type", CREATED_AT, UPDATED_AT),
        )
        oldDatabase.execSQL(
            """INSERT INTO events (
                id, event_type_id, metadata_json, created_at_utc, updated_at_utc,
                observed_at_utc, local_date, local_time, timezone_id, utc_offset_minutes
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""".trimIndent(),
            arrayOf<Any?>(
                EVENT_ID, TYPE_ID, null, CREATED_AT, UPDATED_AT,
                OBSERVED_AT, LOCAL_DATE, LOCAL_TIME, TIME_ZONE, OFFSET_MINUTES,
            ),
        )
        oldDatabase.execSQL(
            """INSERT INTO settings (
                id, reminders_enabled, reminder_times, reminder_days, quiet_start, quiet_end
            ) VALUES (?, ?, ?, ?, ?, ?)""".trimIndent(),
            arrayOf<Any>(1, 0, "08:30,12:15", 17, "22:00:00.000", "07:00:00.000"),
        )
        oldDatabase.close()

        val database = Room.databaseBuilder(context, PulseDatabase::class.java, databaseName)
            .addMigrations(PulseDatabase.MIGRATION_1_2)
            .allowMainThreadQueries()
            .build()
        try {
            val sql = database.openHelper.readableDatabase

            sql.query("SELECT * FROM checkins WHERE id = ?", arrayOf(CHECKIN_ID)).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(CHECKIN_ID, cursor.getString(cursor.getColumnIndexOrThrow("id")))
                assertEquals(4, cursor.getInt(cursor.getColumnIndexOrThrow("mood")))
                assertEquals(2, cursor.getInt(cursor.getColumnIndexOrThrow("energy")))
                assertEquals(5, cursor.getInt(cursor.getColumnIndexOrThrow("libido")))
                assertEquals(OBSERVED_AT, cursor.getString(cursor.getColumnIndexOrThrow("observed_at_utc")))
                assertEquals(LOCAL_DATE, cursor.getString(cursor.getColumnIndexOrThrow("local_date")))
                assertEquals(LOCAL_TIME, cursor.getString(cursor.getColumnIndexOrThrow("local_time")))
                assertEquals(TIME_ZONE, cursor.getString(cursor.getColumnIndexOrThrow("timezone_id")))
                assertEquals(OFFSET_MINUTES, cursor.getInt(cursor.getColumnIndexOrThrow("utc_offset_minutes")))
                assertEquals(CREATED_AT, cursor.getString(cursor.getColumnIndexOrThrow("created_at_utc")))
                assertEquals(UPDATED_AT, cursor.getString(cursor.getColumnIndexOrThrow("updated_at_utc")))
            }
            sql.query("SELECT * FROM events WHERE id = ?", arrayOf(EVENT_ID)).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(EVENT_ID, cursor.getString(cursor.getColumnIndexOrThrow("id")))
                assertEquals(TYPE_ID, cursor.getString(cursor.getColumnIndexOrThrow("event_type_id")))
                assertEquals(OBSERVED_AT, cursor.getString(cursor.getColumnIndexOrThrow("observed_at_utc")))
                assertEquals(LOCAL_DATE, cursor.getString(cursor.getColumnIndexOrThrow("local_date")))
                assertEquals(OFFSET_MINUTES, cursor.getInt(cursor.getColumnIndexOrThrow("utc_offset_minutes")))
            }
            sql.query("SELECT * FROM event_types WHERE id = ?", arrayOf(TYPE_ID)).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(TYPE_ID, cursor.getString(cursor.getColumnIndexOrThrow("id")))
                assertEquals("Synthetic type", cursor.getString(cursor.getColumnIndexOrThrow("display_name")))
                assertEquals(CREATED_AT, cursor.getString(cursor.getColumnIndexOrThrow("created_at_utc")))
                assertEquals(UPDATED_AT, cursor.getString(cursor.getColumnIndexOrThrow("updated_at_utc")))
            }
            sql.query("SELECT * FROM settings WHERE id = 1").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(cursor.getColumnIndexOrThrow("reminders_enabled")))
                assertEquals("08:30,12:15", cursor.getString(cursor.getColumnIndexOrThrow("reminder_times")))
                assertEquals(17, cursor.getInt(cursor.getColumnIndexOrThrow("reminder_days")))
                assertEquals("22:00:00.000", cursor.getString(cursor.getColumnIndexOrThrow("quiet_start")))
                assertEquals("07:00:00.000", cursor.getString(cursor.getColumnIndexOrThrow("quiet_end")))
            }

            sql.query(
                "EXPLAIN QUERY PLAN SELECT * FROM checkins WHERE local_date = ? AND observed_at_utc = ?",
                arrayOf(LOCAL_DATE, OBSERVED_AT),
            ).use { cursor ->
                val detailColumn = cursor.getColumnIndexOrThrow("detail")
                var usesCompositeIndex = false
                while (cursor.moveToNext()) {
                    usesCompositeIndex = usesCompositeIndex ||
                        cursor.getString(detailColumn).contains("index_checkins_local_date_observed_at_utc")
                }
                assertTrue("query plan should use the composite check-in index", usesCompositeIndex)
            }
        } finally {
            database.close()
        }
    }

    private companion object {
        const val CHECKIN_ID = "checkin-migration-1"
        const val TYPE_ID = "event-type-migration-1"
        const val EVENT_ID = "event-migration-1"
        const val CREATED_AT = "2026-03-01T09:10:11.123Z"
        const val UPDATED_AT = "2026-03-02T10:11:12.456Z"
        const val OBSERVED_AT = "2026-03-01T15:16:17.890Z"
        const val LOCAL_DATE = "2026-03-01"
        const val LOCAL_TIME = "09:16:17.890"
        const val TIME_ZONE = "America/Chicago"
        const val OFFSET_MINUTES = -360
    }
}
