package com.blkfinch.pulse.ui

import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.blkfinch.pulse.data.PulseDatabase
import com.blkfinch.pulse.data.PulseRepository
import com.blkfinch.pulse.time.PulseClock
import com.blkfinch.pulse.ui.theme.PulseTheme
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TodayNavigationTest {
    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val databaseName = "test-today-nav-${UUID.randomUUID()}.db"
    private val chicago = ZoneId.of("America/Chicago")
    private val losAngeles = ZoneId.of("America/Los_Angeles")
    private val zone = AtomicReference(chicago)
    // 2026-03-11T04:59:59.900Z is 23:59:59.900 on 10 March in Chicago (CDT, UTC-5).
    private var now = Instant.parse("2026-03-11T04:59:59.900Z")
    private val clock = object : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = this
        override fun instant(): Instant = now
    }
    private lateinit var database: PulseDatabase
    private lateinit var repository: PulseRepository

    @Before
    fun setUp() {
        database = PulseDatabase.open(context, databaseName, clock)
        repository = PulseRepository(database, clock) { zone.get() }
    }

    @After
    fun tearDown() {
        database.close()
        context.deleteDatabase(databaseName)
    }

    @Test
    fun todayOpenInspectUsesCurrentLocalDateAcrossMidnightAndZoneChange() {
        val pulseClock = PulseClock(clock) { zone.get() }
        compose.setContent {
            PulseTheme { PulseNav(repository, pulseClock) }
        }
        waitForText("Tue, 10 Mar 2026")

        compose.onNodeWithTag("today-daily-records").performClick()
        waitForTag("inspect-screen")
        compose.onNodeWithTag("inspect-date").assertTextEquals("Tuesday, 10 March 2026")
        compose.onNodeWithTag("inspect-back").performClick()
        waitForTag("today-tab")

        // Just after local midnight in Chicago (00:00:59.900 on 11 March).
        now = Instant.parse("2026-03-11T05:00:59.900Z")
        waitForText("Wed, 11 Mar 2026")
        compose.onNodeWithTag("today-daily-records").performClick()
        waitForTag("inspect-screen")
        compose.onNodeWithTag("inspect-date").assertTextEquals("Wednesday, 11 March 2026")
        compose.onNodeWithTag("inspect-back").performClick()
        waitForTag("today-tab")

        now = Instant.parse("2026-03-11T06:59:59.900Z")
        zone.set(losAngeles)
        waitForText("Tue, 10 Mar 2026")
        compose.onNodeWithTag("today-daily-records").performClick()
        waitForTag("inspect-screen")
        compose.onNodeWithTag("inspect-date").assertTextEquals("Tuesday, 10 March 2026")
    }

    private fun waitForTag(tag: String) {
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun waitForText(text: String) {
        compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }
}
