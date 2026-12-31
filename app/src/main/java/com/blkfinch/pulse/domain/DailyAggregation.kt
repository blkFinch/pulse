package com.blkfinch.pulse.domain

import com.blkfinch.pulse.data.CheckInEntity
import java.time.LocalDate

enum class Metric(val wireKey: String) {
    MOOD("mood"),
    ENERGY("energy"),
    LIBIDO("libido");

    // Transitional presentation accessors delegate to the immutable factory catalog.
    val label: String get() = DefaultMetricCatalog.forMetric(this).name
    val descriptors: List<String> get() = DefaultMetricCatalog.forMetric(this).descriptors
    fun descriptorFor(score: Int): String = DefaultMetricCatalog.forMetric(this).descriptorFor(score)

    companion object {
        fun fromWireKey(wireKey: String): Metric? = entries.firstOrNull { it.wireKey == wireKey }
    }
}

data class MetricDailySummary(
    val count: Int,
    val mean: Double?,
) {
    companion object {
        val EMPTY = MetricDailySummary(count = 0, mean = null)
    }
}

data class DailyAggregation(
    val localDate: LocalDate,
    val checkInCount: Int,
    val mood: MetricDailySummary,
    val energy: MetricDailySummary,
    val libido: MetricDailySummary,
) {
    fun summaryFor(metric: Metric): MetricDailySummary = when (metric) {
        Metric.MOOD -> mood
        Metric.ENERGY -> energy
        Metric.LIBIDO -> libido
    }

    companion object {
        fun fromCheckIns(localDate: LocalDate, checkIns: List<CheckInEntity>): DailyAggregation {
            val matching = checkIns.filter { it.observation.localDate == localDate }
            return aggregate(localDate, matching)
        }

        fun byLocalDate(checkIns: List<CheckInEntity>): Map<LocalDate, DailyAggregation> =
            checkIns.groupBy { it.observation.localDate }
                .mapValues { (date, rows) -> aggregate(date, rows) }

        private fun aggregate(localDate: LocalDate, rows: List<CheckInEntity>): DailyAggregation =
            DailyAggregation(
                localDate = localDate,
                checkInCount = rows.size,
                mood = summarize(rows.mapNotNull { it.mood }),
                energy = summarize(rows.mapNotNull { it.energy }),
                libido = summarize(rows.mapNotNull { it.libido }),
            )

        private fun summarize(values: List<Int>): MetricDailySummary {
            if (values.isEmpty()) return MetricDailySummary.EMPTY
            require(values.all { it in 1..5 }) { "Ratings must be between 1 and 5." }
            return MetricDailySummary(
                count = values.size,
                mean = values.sumOf { it.toLong() }.toDouble() / values.size,
            )
        }
    }
}
