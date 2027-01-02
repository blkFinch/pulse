package com.blkfinch.pulse.ui.year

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
    private lateinit var database: PulseDatabase

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val zone = ZoneId.of("America/Chicago")
        val now = Instant.parse("2028-03-12T18:00:00Z")
        database = PulseDatabase.open(this, "year-inspect-recreation.db", Clock.fixed(now, zone))
        val repository = PulseRepository(database, Clock.fixed(now, zone)) { zone }
        setContent {
            PulseTheme { PulseNav(repository, PulseClock(Clock.fixed(now, zone)) { zone }) }
        }
    }

    override fun onDestroy() {
        database.close()
        super.onDestroy()
    }
}
