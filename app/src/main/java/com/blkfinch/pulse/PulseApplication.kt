package com.blkfinch.pulse

import android.app.Application
import com.blkfinch.pulse.data.PulseDatabase
import com.blkfinch.pulse.data.PulseRepository
import com.blkfinch.pulse.time.PulseClock

class PulseApplication : Application() {
    internal val database: PulseDatabase by lazy { PulseDatabase.open(this) }
    val repository: PulseRepository by lazy { PulseRepository(database) }
    val pulseClock: PulseClock by lazy { PulseClock() }
}
