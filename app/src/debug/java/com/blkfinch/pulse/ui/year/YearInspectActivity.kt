package com.blkfinch.pulse.ui.year

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.blkfinch.pulse.data.PulseDatabase
import com.blkfinch.pulse.data.PulseRepository
import com.blkfinch.pulse.time.PulseClock
import com.blkfinch.pulse.ui.PulseNav
import com.blkfinch.pulse.ui.theme.PulseTheme
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

class YearInspectActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repository = repositoryFor(applicationContext)
        val pulseClock = PulseClock(clock) { zone }
        setContent {
            PulseTheme { PulseNav(repository, pulseClock) }
        }
    }

    companion object {
        const val DATABASE_NAME = "year-inspect-recreation.db"
        val zone: ZoneId = ZoneId.of("America/Chicago")
        val now: Instant = Instant.parse("2028-03-12T18:00:00Z")
        val clock: Clock = Clock.fixed(now, zone)
        private var database: PulseDatabase? = null
        private var repository: PulseRepository? = null

        internal fun databaseFor(context: Context): PulseDatabase {
            database?.let { return it }
            return PulseDatabase.open(context.applicationContext, DATABASE_NAME, clock).also { database = it }
        }

        internal fun repositoryFor(context: Context): PulseRepository {
            repository?.let { return it }
            return PulseRepository(databaseFor(context), clock) { zone }.also { repository = it }
        }

        internal fun resetForTests(context: Context) {
            database?.close()
            database = null
            repository = null
            context.applicationContext.deleteDatabase(DATABASE_NAME)
        }
    }
}
