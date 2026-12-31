package com.blkfinch.pulse.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.blkfinch.pulse.domain.DefaultMetricCatalog
import java.time.Clock

@Database(
    entities = [
        CheckInEntity::class,
        EventTypeEntity::class,
        EventEntity::class,
        SettingsEntity::class,
        MetricDefinitionEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
@TypeConverters(StoredValueConverters::class)
internal abstract class PulseDatabase : RoomDatabase() {
    abstract fun pulseDao(): PulseDao

    companion object {
        fun open(context: Context, name: String = "pulse.db", clock: Clock = Clock.systemUTC()): PulseDatabase =
            Room.databaseBuilder(context.applicationContext, PulseDatabase::class.java, name)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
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

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `metric_definitions` (
                        `metric_id` TEXT NOT NULL,
                        `display_name` TEXT NOT NULL,
                        `name_key` TEXT NOT NULL,
                        `score_1` TEXT NOT NULL,
                        `score_2` TEXT NOT NULL,
                        `score_3` TEXT NOT NULL,
                        `score_4` TEXT NOT NULL,
                        `score_5` TEXT NOT NULL,
                        PRIMARY KEY(`metric_id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_metric_definitions_name_key` " +
                        "ON `metric_definitions` (`name_key`)",
                )
                ensureExistingWriteConstraints(db)
                ensureMetricDefinitionConstraints(db)
                seedMetricDefinitions(db)
            }
        }
    }
}

private class InitializeDatabase(private val clock: Clock) : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) {
        // Room cannot declare CHECK constraints on entities. Enforce them at the SQLite boundary.
        ensureExistingWriteConstraints(db)
        ensureMetricDefinitionConstraints(db)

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
        seedMetricDefinitions(db)
    }
}

// Future migrations that rebuild these tables must recreate their triggers in the transaction.
private fun ensureExistingWriteConstraints(db: SupportSQLiteDatabase) {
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
}

private fun ensureMetricDefinitionConstraints(db: SupportSQLiteDatabase) {
    addWriteConstraint(
        db, "metric_definitions", "valid_slot",
        """
        NEW.metric_id NOT IN ('mood', 'energy', 'libido')
        OR trim(NEW.display_name) = ''
        OR trim(NEW.name_key) = ''
        OR trim(NEW.score_1) = ''
        OR trim(NEW.score_2) = ''
        OR trim(NEW.score_3) = ''
        OR trim(NEW.score_4) = ''
        OR trim(NEW.score_5) = ''
        """.trimIndent(),
        "Metric definitions must use a known slot and nonblank text",
    )
}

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
            CREATE TRIGGER IF NOT EXISTS ${table}_${name}_$operation BEFORE $operation ON $table
            WHEN $invalid
            BEGIN SELECT RAISE(ABORT, '$message'); END
            """.trimIndent(),
        )
    }
}

private fun seedMetricDefinitions(db: SupportSQLiteDatabase) {
    DefaultMetricCatalog.definitions.forEach { definition ->
        db.execSQL(
            """
            INSERT INTO metric_definitions (metric_id, display_name, name_key,
                score_1, score_2, score_3, score_4, score_5)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any>(
                definition.metric.wireKey,
                definition.name,
                definition.nameKey,
                definition.descriptors[0],
                definition.descriptors[1],
                definition.descriptors[2],
                definition.descriptors[3],
                definition.descriptors[4],
            ),
        )
    }
}
