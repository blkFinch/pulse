package com.blkfinch.pulse.ui.capture

import android.app.Activity
import android.content.Intent
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.blkfinch.pulse.CaptureActivity
import com.blkfinch.pulse.PulseApplication
import com.blkfinch.pulse.R
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CaptureActivityEntryTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Test
    fun dedicatedEntrySavesOneRowAndReturnsResultOk() {
        val app = ApplicationProvider.getApplicationContext<PulseApplication>()
        val today = LocalDate.now()
        val beforeIds = runBlocking {
            app.repository.observeCheckIns(today).first().map { it.id }.toSet()
        }
        val intent = Intent(app, CaptureActivity::class.java)
        val scenario = ActivityScenario.launchActivityForResult<CaptureActivity>(intent)
        try {
            compose.onNodeWithText(
                app.getString(R.string.daily_averages_label),
                ignoreCase = true,
            ).assertDoesNotExist()
            compose.onNodeWithText(app.getString(R.string.save_check_in)).assertIsNotEnabled()

            compose.onNodeWithContentDescription("Mood, 4 of 5, Good").performClick()
            compose.onNodeWithContentDescription("Energy, 2 of 5, Low").performClick()
            compose.onNodeWithContentDescription("Libido, 3 of 5, Moderate").performClick()
            compose.onNodeWithText(app.getString(R.string.save_check_in)).performClick()

            compose.waitUntil(timeoutMillis = 5_000) {
                scenario.state == Lifecycle.State.DESTROYED
            }
            assertEquals(Activity.RESULT_OK, scenario.result.resultCode)

            val inserted = runBlocking {
                app.repository.observeCheckIns(today).first().filterNot { it.id in beforeIds }
            }
            assertEquals(1, inserted.size)
            assertEquals(4, inserted.single().mood)
            assertEquals(2, inserted.single().energy)
            assertEquals(3, inserted.single().libido)
        } finally {
            scenario.close()
            runBlocking {
                app.repository.observeCheckIns(today).first()
                    .filterNot { it.id in beforeIds }
                    .forEach { row ->
                        app.database.openHelper.writableDatabase.execSQL(
                            "DELETE FROM checkins WHERE id = ?",
                            arrayOf<Any>(row.id),
                        )
                    }
            }
        }
    }
}
