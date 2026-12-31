package com.blkfinch.pulse.data

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.blkfinch.pulse.domain.DailyAggregation
import com.blkfinch.pulse.domain.DefaultMetricCatalog
import com.blkfinch.pulse.domain.Metric
import com.blkfinch.pulse.domain.MetricDefinition
import com.blkfinch.pulse.domain.MetricDefinitionValidationException
import com.blkfinch.pulse.domain.YearSummary
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MetricDefinitionRepositoryTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val databaseName = "metric-definitions-${UUID.randomUUID()}.db"
    private val clock = Clock.fixed(Instant.parse("2026-01-02T05:59:59.123Z"), ZoneOffset.UTC)
    private val chicago = ZoneId.of("America/Chicago")
    private lateinit var database: PulseDatabase

    @Before
    fun open() {
        database = PulseDatabase.open(context, databaseName, clock)
    }

    @After
    fun close() {
        database.close()
        context.deleteDatabase(databaseName)
    }

    @Test
    fun freshInstallSeedsOrderedDefaultsAndReopenNeverReseeds(): Unit = runBlocking {
        var repository = PulseRepository(database, clock) { chicago }
        assertEquals(DefaultMetricCatalog.definitions, repository.observeMetricDefinitions().first())

        val mood = current(repository, Metric.MOOD)
        val updated = repository.updateMetricDefinition(
            metric = Metric.MOOD,
            expectedCurrent = mood,
            name = "Pain",
            descriptors = PAIN_DESCRIPTORS,
        )
        assertEquals(MetricDefinitionUpdateResult.Updated(painDefinition()), updated)

        database.close()
        open()
        repository = PulseRepository(database, clock) { chicago }
        assertEquals(
            listOf(painDefinition()) + DefaultMetricCatalog.definitions.drop(1),
            repository.observeMetricDefinitions().first(),
        )

        val sql = database.openHelper.writableDatabase
        assertThrows(SQLiteConstraintException::class.java) {
            sql.execSQL(
                """
                INSERT INTO metric_definitions (metric_id, display_name, name_key,
                    score_1, score_2, score_3, score_4, score_5)
                VALUES ('pain', 'Pain', 'pain', '1', '2', '3', '4', '5')
                """.trimIndent(),
            )
        }
        assertThrows(SQLiteConstraintException::class.java) {
            sql.execSQL(
                """
                INSERT INTO metric_definitions (metric_id, display_name, name_key,
                    score_1, score_2, score_3, score_4, score_5)
                VALUES ('energy', 'Other', 'pain', '1', '2', '3', '4', '5')
                """.trimIndent(),
            )
        }
    }

    @Test
    fun updateValidatesUniquenessStaleEditorAndNoOp(): Unit = runBlocking {
        val repository = PulseRepository(database, clock) { chicago }
        val mood = current(repository, Metric.MOOD)
        val energy = current(repository, Metric.ENERGY)

        assertEquals(
            MetricDefinitionUpdateResult.Updated(painDefinition()),
            repository.updateMetricDefinition(Metric.MOOD, mood, "Pain", PAIN_DESCRIPTORS),
        )
        val duplicate = assertThrows(MetricDefinitionUpdateException.DuplicateName::class.java) {
            runBlocking {
                repository.updateMetricDefinition(Metric.ENERGY, energy, " pain ", PAIN_DESCRIPTORS)
            }
        }
        assertEquals(Metric.MOOD, duplicate.conflictingMetric)
        assertEquals(energy, current(repository, Metric.ENERGY))

        assertEquals(
            MetricDefinitionUpdateResult.Unchanged(painDefinition()),
            repository.updateMetricDefinition(Metric.MOOD, painDefinition(), "Pain", PAIN_DESCRIPTORS),
        )
        val stale = assertThrows(MetricDefinitionUpdateException.Stale::class.java) {
            runBlocking {
                repository.updateMetricDefinition(Metric.MOOD, mood, "Joy", PAIN_DESCRIPTORS)
            }
        }
        assertEquals(painDefinition(), stale.current)
        assertEquals(painDefinition(), current(repository, Metric.MOOD))

        assertThrows(MetricDefinitionValidationException.Blank::class.java) {
            runBlocking {
                repository.updateMetricDefinition(Metric.MOOD, painDefinition(), "   ", PAIN_DESCRIPTORS)
            }
        }
        assertThrows(MetricDefinitionValidationException.DescriptorCount::class.java) {
            runBlocking {
                repository.updateMetricDefinition(
                    Metric.MOOD,
                    painDefinition(),
                    "Joy",
                    listOf("One", "Two", "Three", "Four"),
                )
            }
        }
        assertEquals(painDefinition(), current(repository, Metric.MOOD))
    }

    @Test
    fun observationBeforeSaveRequiresConfirmationAndCancelPreservesDefinition(): Unit = runBlocking {
        val repository = PulseRepository(database, clock) { chicago }
        val mood = current(repository, Metric.MOOD)
        val energy = current(repository, Metric.ENERGY)
        val libido = current(repository, Metric.LIBIDO)
        repository.saveCheckIn(mood = 4, energy = null, libido = null)

        val required = repository.updateMetricDefinition(Metric.MOOD, mood, "Pain", PAIN_DESCRIPTORS)
        assertTrue(required is MetricDefinitionUpdateResult.ConfirmationRequired)
        required as MetricDefinitionUpdateResult.ConfirmationRequired
        assertEquals(Metric.MOOD, required.metric)
        assertEquals(mood, required.current)
        assertEquals(painDefinition(), required.proposed)
        assertEquals(mood, current(repository, Metric.MOOD))

        // Energy and libido have no non-null observations, so they update without a warning.
        assertEquals(
            MetricDefinitionUpdateResult.Updated(energy.copy(name = "Drive")),
            repository.updateMetricDefinition(Metric.ENERGY, energy, "Drive", energy.descriptors),
        )
        assertEquals(
            MetricDefinitionUpdateResult.Updated(libido.copy(name = "Desire")),
            repository.updateMetricDefinition(Metric.LIBIDO, libido, "Desire", libido.descriptors),
        )
        assertEquals(
            MetricDefinitionUpdateResult.Updated(painDefinition()),
            repository.updateMetricDefinition(
                Metric.MOOD,
                mood,
                "Pain",
                PAIN_DESCRIPTORS,
                confirmation = required.confirmation,
            ),
        )
    }

    @Test
    fun staleConfirmationAndCompetingEditRequireReload(): Unit = runBlocking {
        val repository = PulseRepository(database, clock) { chicago }
        val mood = current(repository, Metric.MOOD)
        val energy = current(repository, Metric.ENERGY)
        repository.saveCheckIn(mood = 4, energy = 3, libido = null)

        val first = repository.updateMetricDefinition(Metric.MOOD, mood, "Pain", PAIN_DESCRIPTORS)
            as MetricDefinitionUpdateResult.ConfirmationRequired
        val competing = repository.updateMetricDefinition(Metric.MOOD, mood, "Joy", PAIN_DESCRIPTORS)
            as MetricDefinitionUpdateResult.ConfirmationRequired
        val joy = mood.copy(name = "Joy", descriptors = PAIN_DESCRIPTORS)
        assertEquals(
            MetricDefinitionUpdateResult.Updated(joy),
            repository.updateMetricDefinition(
                Metric.MOOD,
                mood,
                "Joy",
                PAIN_DESCRIPTORS,
                confirmation = competing.confirmation,
            ),
        )
        val stale = assertThrows(MetricDefinitionUpdateException.Stale::class.java) {
            runBlocking {
                repository.updateMetricDefinition(
                    Metric.MOOD,
                    mood,
                    "Pain",
                    PAIN_DESCRIPTORS,
                    confirmation = first.confirmation,
                )
            }
        }
        assertEquals(joy, stale.current)
        assertEquals(joy, current(repository, Metric.MOOD))

        val energyReview = repository.updateMetricDefinition(
            Metric.ENERGY,
            energy,
            "Drive",
            energy.descriptors,
        ) as MetricDefinitionUpdateResult.ConfirmationRequired
        assertThrows(MetricDefinitionUpdateException.StaleConfirmation::class.java) {
            runBlocking {
                repository.updateMetricDefinition(
                    Metric.ENERGY,
                    energy,
                    "Other",
                    energy.descriptors,
                    confirmation = energyReview.confirmation,
                )
            }
        }
        assertThrows(MetricDefinitionUpdateException.StaleConfirmation::class.java) {
            runBlocking {
                repository.updateMetricDefinition(
                    Metric.ENERGY,
                    energy,
                    "Drive",
                    energy.descriptors,
                    confirmation = energyReview.confirmation.copy(metric = Metric.MOOD),
                )
            }
        }
        assertEquals(energy, current(repository, Metric.ENERGY))
    }

    @Test
    fun competingEditsCannotCreateDuplicateNames(): Unit = runBlocking {
        val repository = PulseRepository(database, clock) { chicago }
        val mood = current(repository, Metric.MOOD)
        val energy = current(repository, Metric.ENERGY)

        val outcomes = coroutineScope {
            listOf(
                async {
                    runCatching {
                        repository.updateMetricDefinition(Metric.MOOD, mood, "Pain", PAIN_DESCRIPTORS)
                    }
                },
                async {
                    runCatching {
                        repository.updateMetricDefinition(Metric.ENERGY, energy, "Pain", PAIN_DESCRIPTORS)
                    }
                },
            ).awaitAll()
        }

        assertEquals(1, outcomes.count { it.isSuccess })
        val failure = outcomes.single { it.isFailure }.exceptionOrNull()
        assertTrue(failure is MetricDefinitionUpdateException.DuplicateName)
        val definitions = repository.observeMetricDefinitions().first()
        assertEquals(1, definitions.count { it.nameKey == "pain" })
    }

    @Test
    fun resetUsesCatalogValidationAndConfirmationPath(): Unit = runBlocking {
        val repository = PulseRepository(database, clock) { chicago }
        val defaultMood = current(repository, Metric.MOOD)
        repository.updateMetricDefinition(Metric.MOOD, defaultMood, "Pain", PAIN_DESCRIPTORS)
        repository.saveCheckIn(mood = 4, energy = null, libido = null)

        val required = repository.resetMetricDefinition(Metric.MOOD, painDefinition())
            as MetricDefinitionUpdateResult.ConfirmationRequired
        assertEquals(defaultMood, required.proposed)
        assertEquals(painDefinition(), current(repository, Metric.MOOD))

        assertEquals(
            MetricDefinitionUpdateResult.Updated(defaultMood),
            repository.resetMetricDefinition(
                Metric.MOOD,
                painDefinition(),
                confirmation = required.confirmation,
            ),
        )
        assertEquals(
            MetricDefinitionUpdateResult.Unchanged(defaultMood),
            repository.resetMetricDefinition(Metric.MOOD, defaultMood),
        )

        // Rename mood to Energy, then resetting customized energy to its default must conflict.
        val defaultEnergy = current(repository, Metric.ENERGY)
        repository.updateMetricDefinition(Metric.ENERGY, defaultEnergy, "Vigor", defaultEnergy.descriptors)
        val renamed = repository.updateMetricDefinition(
            Metric.MOOD,
            defaultMood,
            "Energy",
            PAIN_DESCRIPTORS,
        ) as MetricDefinitionUpdateResult.ConfirmationRequired
        repository.updateMetricDefinition(
            Metric.MOOD,
            defaultMood,
            "Energy",
            PAIN_DESCRIPTORS,
            confirmation = renamed.confirmation,
        )
        val conflict = assertThrows(MetricDefinitionUpdateException.DuplicateName::class.java) {
            runBlocking {
                repository.resetMetricDefinition(Metric.ENERGY, current(repository, Metric.ENERGY))
            }
        }
        assertEquals(Metric.MOOD, conflict.conflictingMetric)
        assertEquals(
            defaultEnergy.copy(name = "Vigor"),
            current(repository, Metric.ENERGY),
        )
    }

    @Test
    fun renameKeepsDailyAndAnnualSummariesIdentical(): Unit = runBlocking {
        val repository = PulseRepository(database, clock) { chicago }
        repository.saveCheckIn(mood = 1, energy = 2, libido = null)
        repository.saveCheckIn(mood = 5, energy = null, libido = null)
        val day = LocalDate.parse("2026-01-01")
        val beforeCheckIns = repository.observeCheckIns(day).first()
        val beforeDaily = DailyAggregation.fromCheckIns(day, beforeCheckIns)
        val beforeAnnual = YearSummary.from(2026, beforeCheckIns, emptyList())

        val mood = current(repository, Metric.MOOD)
        val required = repository.updateMetricDefinition(Metric.MOOD, mood, "Pain", PAIN_DESCRIPTORS)
            as MetricDefinitionUpdateResult.ConfirmationRequired
        repository.updateMetricDefinition(
            Metric.MOOD,
            mood,
            "Pain",
            PAIN_DESCRIPTORS,
            confirmation = required.confirmation,
        )

        val afterCheckIns = repository.observeCheckIns(day).first()
        assertEquals(beforeCheckIns, afterCheckIns)
        assertEquals(beforeDaily, DailyAggregation.fromCheckIns(day, afterCheckIns))
        assertEquals(beforeAnnual, YearSummary.from(2026, afterCheckIns, emptyList()))
        assertEquals(painDefinition(), current(repository, Metric.MOOD))
    }

    private suspend fun current(repository: PulseRepository, metric: Metric): MetricDefinition =
        repository.observeMetricDefinitions().first().first { it.metric == metric }

    private fun painDefinition() = MetricDefinition(Metric.MOOD, "Pain", PAIN_DESCRIPTORS)

    private companion object {
        val PAIN_DESCRIPTORS = listOf("None", "Mild", "Moderate", "Severe", "Extreme")
    }
}
