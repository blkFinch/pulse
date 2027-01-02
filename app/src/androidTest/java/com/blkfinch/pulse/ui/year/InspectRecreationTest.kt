package com.blkfinch.pulse.ui.year

import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InspectRecreationTest {
    @get:Rule val compose = createAndroidComposeRule<YearInspectActivity>()

    @Test
    fun navigatedDateSurvivesActivityRecreation() {
        compose.onNodeWithTag("year-tab").performClick()
        waitForTag("year-open-day")
        compose.onNodeWithTag("year-open-day").performScrollTo().performClick()
        waitForTag("inspect-screen")
        compose.onNodeWithTag("inspect-date").assertTextEquals("Sunday, 12 March 2028")
        compose.onNodeWithTag("inspect-next-day").performScrollTo().performClick()
        compose.onNodeWithTag("inspect-date").assertTextEquals("Monday, 13 March 2028")

        compose.activityRule.scenario.recreate()

        waitForTag("inspect-screen")
        compose.onNodeWithTag("inspect-date").assertTextEquals("Monday, 13 March 2028")
    }

    private fun waitForTag(tag: String) {
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    }
}
