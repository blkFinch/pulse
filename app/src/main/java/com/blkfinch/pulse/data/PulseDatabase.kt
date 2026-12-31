package com.blkfinch.pulse.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.time.Clock

@Database(
    entities = [CheckInEntity::class, EventTypeEntity::class, EventEntity::class, SettingsEntity::class],
    version = 2,
    exportSchema = true,
)
@TypeConverters(StoredValueConverters::class)
internal abstract class PulseDatabase : RoomDatabase() {
    abstract fun pulseDao(): PulseDao

    companion object {
        fun open(context: Context, name: String = "pulse.db", clock: Clock = Clock.systemUTC()): PulseDatabase =
            Room.databaseBuilder(context.applicationContext, PulseDatabase::class.java, name)
                .addMigrations(MIGRATION_1_2)
                .addCallback(InitializeDatabase(clock))
                .build()

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_checkins_local_date_observed_at_utc " +
                        "ON checkins (local_date, observed_at_utc)",
                )
            }
        }
    }
}

private class InitializeDatabase(private val clock: Clock) : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) {
        // Room cannot declare CHECK constraints on entities. Enforce them at the SQLite boundary.
        val invalidRating = listOf("mood", "energy", "libido").joinToString(" OR ") { metric ->
            "(NEW.$metric IS NOT NULL AND (typeof(NEW.$metric) != 'integer' OR NEW.$metric NOT BETWEEN 1 AND 5))"
        }
        addWriteConstraint(
            db, "checkins", "valid_ratings",
            "$invalidRating OR (NEW.mood IS NULL AND NEW.energy IS NULL AND NEW.libido IS NULL)",
            "A check-in needs at least one rating and all ratings must be integers from 1 to 5",
        )
        addWriteConstraint(
            db, "event_types", "active_name",
            """
            NEW.archived NOT IN (0, 1)
            OR (NEW.archived = 1 AND NEW.active_name_key IS NOT NULL)
            OR (NEW.archived = 0 AND (NEW.active_name_key IS NULL OR trim(NEW.active_name_key) = ''))
            """.trimIndent(),
            "Only active event types must have a nonblank active-name key",
        )
        addWriteConstraint(
            db, "settings", "singleton",
            """
            NEW.id != ${SettingsEntity.ID} OR NEW.reminders_enabled NOT IN (0, 1)
            OR NEW.reminder_days NOT BETWEEN 0 AND 127
            OR ((NEW.quiet_start IS NULL) != (NEW.quiet_end IS NULL))
            """.trimIndent(),
            "Invalid reminder settings row",
        )

        val converters = StoredValueConverters()
        val seededAt = converters.encodeInstant(clock.instant())
        DefaultEventTypes.definitions.forEachIndexed { order, (id, name) ->
            db.execSQL(
                """
                INSERT INTO event_types (id, display_name, sort_order, archived, active_name_key,
                    created_at_utc, updated_at_utc) VALUES (?, ?, ?, 0, ?, ?, ?)
                """.trimIndent(),
                arrayOf<Any>(id, name, order, activeEventTypeKey(name), seededAt, seededAt),
            )
        }
        val settings = ReminderSettings()
        db.execSQL(
            "INSERT INTO settings (id, reminders_enabled, reminder_times, reminder_days) VALUES (?, ?, ?, ?)",
            arrayOf<Any>(
                SettingsEntity.ID, if (settings.enabled) 1 else 0,
                converters.encodeTimes(settings.times), converters.encodeDays(settings.days),
            ),
        )
    }

    // Future migrations that rebuild these tables must recreate their triggers in the transaction.
    private fun addWriteConstraint(
        db: SupportSQLiteDatabase,
        table: String,
        name: String,
        invalid: String,
        message: String,
    ) {
        for (operation in listOf("INSERT", "UPDATE")) {
            db.execSQL(
                """
                CREATE TRIGGER ${table}_${name}_$operation BEFORE $operation ON $table
                WHEN $invalid
                BEGIN SELECT RAISE(ABORT, '$message'); END
                """.trimIndent(),
            )
        }
    }
}
