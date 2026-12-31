package com.blkfinch.pulse.domain

import com.blkfinch.pulse.data.CheckInEntity
import com.blkfinch.pulse.data.EventEntity
import java.time.LocalDate
import kotlin.math.floor

/**
 * Annual metric view derived from recorded local dates in one calendar year.
 *
 * Daily means and sample counts come from [DailyAggregation] and stay unrounded. The annual mean
 * averages those unrounded daily means, giving every day with at least one sample equal weight;
 * missing days are excluded rather than treated as zero.
 */
data class MetricYearSummary(
    val metric: Metric,
    val loggedDays: Map<LocalDate, MetricDailySummary>,
    val annualMean: Double?,
) {
    val includedDays: Int get() = loggedDays.size

    fun dailySummary(date: LocalDate): MetricDailySummary =
        loggedDays[date] ?: MetricDailySummary.EMPTY

    /** Rounded palette category for the day's mean, or null when the metric has no samples. */
    fun pixelCategory(date: LocalDate): Int? =
        dailySummary(date).mean?.let(YearSummary::pixelCategory)
}

/**
 * Annual event counts for one event type, keyed by recorded local date.
 *
 * Occurrences are counted directly from events, independent of check-ins. A day absent from
 * [countsByDay] is blank: no occurrence was logged, not a claim that the activity did not happen.
 */
data class EventYearSummary(
    val eventTypeId: String,
    val countsByDay: Map<LocalDate, Int>,
) {
    val recordedDays: Int get() = countsByDay.size

    val totalOccurrences: Int get() = countsByDay.values.sum()

    fun occurrenceCount(date: LocalDate): Int = countsByDay[date] ?: 0

    /** Event count category 1–5+, or null for a blank day with no recorded occurrences. */
    fun pixelCategory(date: LocalDate): Int? =
        countsByDay[date]?.takeIf { it > 0 }?.let(YearSummary::eventPixelCategory)
}

/**
 * Summaries for one calendar year, derived only from stored raw rows.
 */
data class YearSummary(
    val year: Int,
    val metricSummaries: Map<Metric, MetricYearSummary>,
    val eventSummaries: Map<String, EventYearSummary>,
) {
    fun metric(metric: Metric): MetricYearSummary = metricSummaries.getValue(metric)

    fun events(eventTypeId: String): EventYearSummary =
        eventSummaries[eventTypeId] ?: EventYearSummary(eventTypeId, emptyMap())

    companion object {
        fun from(
            year: Int,
            checkIns: List<CheckInEntity>,
            events: List<EventEntity>,
        ): YearSummary {
            val inYearCheckIns = checkIns.filter { it.observation.localDate.year == year }
            val daily = DailyAggregation.byLocalDate(inYearCheckIns)
            val metrics = Metric.entries.associateWith { metric ->
                val loggedDays = daily
                    .mapValues { (_, day) -> day.summaryFor(metric) }
                    .filterValues { it.mean != null }
                val means = loggedDays.values.mapNotNull { it.mean }
                MetricYearSummary(
                    metric = metric,
                    loggedDays = loggedDays,
                    annualMean = if (means.isEmpty()) null else means.sum() / means.size,
                )
            }
            val inYearEvents = events.filter { it.observation.localDate.year == year }
            val eventsByType = inYearEvents
                .groupBy { it.eventTypeId }
                .mapValues { (eventTypeId, typeEvents) ->
                    EventYearSummary(
                        eventTypeId = eventTypeId,
                        countsByDay = typeEvents.groupingBy { it.observation.localDate }.eachCount(),
                    )
                }
            return YearSummary(year, metrics, eventsByType)
        }

        /** Nearest whole palette category, rounding exact halves upward. */
        fun pixelCategory(mean: Double): Int {
            require(mean.isFinite() && mean in 1.0..5.0) { "Metric mean must be between 1 and 5." }
            return floor(mean + 0.5).toInt()
        }

        /** Event count category 1–5+, capping counts above five. */
        fun eventPixelCategory(count: Int): Int {
            require(count >= 1) { "Event count must be positive." }
            return count.coerceAtMost(5)
        }
    }
}
