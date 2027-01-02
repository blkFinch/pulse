package com.blkfinch.pulse.ui.year

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable

class YearInspectActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        content?.let { setContent(content = it) }
    }

    companion object {
        var content: (@Composable () -> Unit)? = null
    }
}
