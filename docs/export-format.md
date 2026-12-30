# Pulse export format (version 1)

Pulse exports one ZIP archive that captures the complete local state: every check-in, every
event occurrence, every event type (including archived ones) and the user's settings. The archive
is produced from a single read transaction, so the five members always agree with one another.

This document is the public interface for analysis and restore tools. The format version is
independent of the Room schema version. Version **1** is authoritative for the first release.

## Archive layout

| Member | Contents |
| --- | --- |
| `manifest.json` | Format version, UTC export time, full-snapshot flag and per-CSV row counts |
| `checkins.csv` | One row per check-in, including skipped (null) ratings and all time fields |
| `events.csv` | One row per occurrence, including the event type ID and original metadata JSON |
| `event_types.csv` | All default and custom types with IDs, labels, display order and archive state |
| `backup.json` | Versioned, restorable copy of all records, event types and settings |

`manifest.json` and `backup.json` are UTF-8 JSON. The CSV members are UTF-8 with a header row.

## Encoding rules

- **CSV.** RFC 4180. Every record is terminated by CRLF (`\r\n`). A field is quoted with `"` when it
  contains a comma, a double quote, a carriage return or a line feed; an embedded `"` is doubled
  (`""`). A **null** value is written as an empty field and never as `0` or a placeholder.
- **Times.** UTC instants are ISO 8601 and always end in `Z` with millisecond precision
  (`2026-01-02T06:00:00.000Z`). Recorded local dates are ISO 8601 dates (`2026-01-02`). Recorded
  local times use `HH:mm:ss.SSS`.
- **Offsets.** `utc_offset_minutes` is a signed whole number of minutes from UTC (`-360`).
- **Booleans in CSV.** `archived` is `0` (active) or `1` (archived). Boolean fields in JSON use
  `true`/`false`.
- **Settings clocks.** Reminder times and quiet-hour bounds use `HH:mm` local time.
- **Weekdays.** `days` uses ISO weekday numbers: 1 = Monday … 7 = Sunday.
- **Ratings.** The mood, energy and libido scales are 1–5. A skipped rating is `null` (JSON) or an
  empty field (CSV). Missing is distinct from a low score.

## manifest.json

```json
{
  "format_version": 1,
  "exported_at_utc": "2026-01-02T06:00:00.000Z",
  "full_snapshot": true,
  "row_counts": {
    "checkins": 1,
    "events": 1,
    "event_types": 2
  }
}
```

`full_snapshot` is always `true`: the archive replaces the entire local state on restore. `row_counts`
gives the number of data rows (excluding the header) in each CSV member.

## checkins.csv

Column order is fixed:

`id, observed_at_utc, local_date, local_time, timezone_id, utc_offset_minutes, mood, energy, libido, created_at_utc, updated_at_utc`

- `id` — stable UUIDv4 for the check-in.
- `observed_at_utc` — the observation instant, `Z`-terminated, millisecond precision.
- `local_date`, `local_time`, `timezone_id`, `utc_offset_minutes` — the recorded local context at the
  time of observation. Travel and daylight-saving transitions never rewrite these unless the user
  explicitly edits the timestamp.
- `mood`, `energy`, `libido` — integers 1–5, or empty when skipped. At least one is non-null.
- `created_at_utc`, `updated_at_utc` — record audit instants.

## events.csv

Column order is fixed:

`id, observed_at_utc, local_date, local_time, timezone_id, utc_offset_minutes, event_type_id, metadata_json, created_at_utc, updated_at_utc`

- `id` — stable UUIDv4 for the occurrence.
- `event_type_id` — joins to `event_types.csv.id`. See “Join” below.
- `metadata_json` — the original metadata JSON, or empty when absent. The first release stores no
  metadata, so this is normally empty.

## event_types.csv

Column order is fixed:

`id, display_name, sort_order, archived, created_at_utc, updated_at_utc`

- `id` — stable UUIDv4. The six default types use fixed UUIDs shared across installations.
- `display_name` — the current label. Renaming a type preserves its `id` and all occurrence history.
- `sort_order` — display order among the types.
- `archived` — `1` when the type is hidden from capture; its history and identity are retained.

## backup.json

```json
{
  "format_version": 1,
  "checkins": [ /* records as in checkins.csv */ ],
  "events": [ /* records as in events.csv */ ],
  "event_types": [ /* records as in event_types.csv */ ],
  "settings": {
    "enabled": true,
    "times": ["09:00", "12:00", "15:00", "18:00", "21:00"],
    "days": [1, 2, 3, 4, 5, 6, 7],
    "quiet_hours": null
  }
}
```

Record objects use the spec's logical field names and types. JSON nulls mark missing ratings,
missing metadata and an unset quiet window. A configured quiet window looks like:

```json
"quiet_hours": { "start": "12:10", "end": "13:00" }
```

Reminder settings are included even before the reminder scheduler ships, so a restore can replace
them atomically with the records.

## Join

Every occurrence joins to its type by **stable UUID**: `events.event_type_id` → `event_types.id`.
A reader can therefore group occurrences by type and recorded local date without relying on labels,
which may contain commas, quotes or line breaks. Archived types are exported and remain joinable.

## Privacy

An exported archive leaves app-private storage. Depending on where the user saves it, other apps or
sync services may be able to read it. Save exports somewhere private and delete them when no longer
needed. No export happens without an explicit user action.

## Versioning and restore

`format_version` is `1` for this release. A restore must reject any unsupported version and leave
local data unchanged. Restoring a valid snapshot replaces all records, event types and settings in a
single transaction; restore is implemented in the personal-release milestone.

## Example

A synthetic, self-consistent archive lives in [`examples/pulse-v1/`](examples/pulse-v1/). It is
shown with LF line endings for readability; the exporter writes CRLF.
