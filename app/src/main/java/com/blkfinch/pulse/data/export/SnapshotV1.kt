package com.blkfinch.pulse.data.export

import com.blkfinch.pulse.data.CheckInEntity
import com.blkfinch.pulse.data.EventEntity
import com.blkfinch.pulse.data.EventTypeEntity
import com.blkfinch.pulse.data.ReminderSettings
import java.time.Instant

/**
 * The export format version written to `manifest.json` and `backup.json`.
 *
 * Kept independent of the Room schema version. Restore rejects unsupported versions.
 */
const val SNAPSHOT_FORMAT_VERSION: Int = 1

/** Row counts the manifest reports for each CSV member. */
data class SnapshotRowCounts(
    val checkins: Int,
    val events: Int,
    val eventTypes: Int,
)

/**
 * One consistent, transactional read of every stored record, definition and setting.
 *
 * Built inside a single Room transaction so the five archive members can never disagree.
 * The repository only mutates on commit, so a snapshot is an immutable point in time.
 */
data class SnapshotV1(
    val exportedAtUtc: Instant,
    val checkIns: List<CheckInEntity>,
    val events: List<EventEntity>,
    val eventTypes: List<EventTypeEntity>,
    val settings: ReminderSettings,
) {
    val rowCounts: SnapshotRowCounts
        get() = SnapshotRowCounts(
            checkins = checkIns.size,
            events = events.size,
            eventTypes = eventTypes.size,
        )
}
