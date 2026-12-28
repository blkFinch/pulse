package com.blkfinch.pulse

import android.app.Application
import com.blkfinch.pulse.data.PulseDatabase
import com.blkfinch.pulse.data.PulseRepository

class PulseApplication : Application() {
    val repository: PulseRepository by lazy { PulseRepository(PulseDatabase.open(this)) }
}
