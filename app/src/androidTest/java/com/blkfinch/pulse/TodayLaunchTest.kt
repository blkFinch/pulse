package com.blkfinch.pulse

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TodayLaunchTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun launchesIntoToday() {
        val activity = compose.activity
        compose.onNodeWithText(activity.getString(R.string.today_title), ignoreCase = true)
            .assertIsDisplayed()
        compose.onNodeWithTag("today-tab").assertIsSelected()
        compose.onNodeWithText(activity.getString(R.string.today_empty)).assertIsDisplayed()
    }
}
