package com.blkfinch.pulse.data.export

import com.blkfinch.pulse.data.CheckInEntity
import com.blkfinch.pulse.data.EventEntity
import com.blkfinch.pulse.data.EventTypeEntity
import com.blkfinch.pulse.data.ReminderSettings
import com.blkfinch.pulse.domain.MetricDefinition
import java.time.Instant

/**
 * The export format version written to `manifest.json` and `backup.json`.
 *
 * Kept independent of the Room schema version. Version 1 shipped without metric definitions;
 * version 2 adds `metric_definitions.csv` and the matching `backup.json` definitions while
 * keeping every v1 column, cell meaning and null encoding unchanged.
 */
const val SNAPSHOT_FORMAT_VERSION: Int = 2

/** Row counts the manifest reports for each CSV member. */
data class SnapshotRowCounts(
    val checkins: Int,
    val events: Int,
    val eventTypes: Int,
    val metricDefinitions: Int,
)

/**
 * One consistent, transactional read of every stored record, definition and setting.
 *
 * Built inside a single Room transaction so the six archive members can never disagree.
 * The repository only mutates on commit, so a snapshot is an immutable point in time.
 */
data class SnapshotV2(
    val exportedAtUtc: Instant,
    val checkIns: List<CheckInEntity>,
    val events: List<EventEntity>,
    val eventTypes: List<EventTypeEntity>,
    val metricDefinitions: List<MetricDefinition>,
    val settings: ReminderSettings,
) {
    val rowCounts: SnapshotRowCounts
        get() = SnapshotRowCounts(
            checkins = checkIns.size,
            events = events.size,
            eventTypes = eventTypes.size,
            metricDefinitions = metricDefinitions.size,
        )
}
