package com.blkfinch.pulse

import android.app.Application
import com.blkfinch.pulse.data.PulseDatabase
import com.blkfinch.pulse.data.PulseRepository

class PulseApplication : Application() {
    internal val database: PulseDatabase by lazy { PulseDatabase.open(this) }
    val repository: PulseRepository by lazy { PulseRepository(database) }
}
