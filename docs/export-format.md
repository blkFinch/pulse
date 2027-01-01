# Pulse export format (versions 1 and 2)

Pulse exports one ZIP archive that captures the complete local state: every check-in, every
event occurrence, every event type (including archived ones), the current metric definitions
and the user's settings. The archive is produced from a single read transaction, so its members
always agree with one another.

This document is the public interface for analysis and restore tools. The format version is
independent of the Room schema version. Version **2** is the current format; version **1** is
the first shipped layout and remains supported for restore.

## Archive layout

| Member | Version | Contents |
| --- | --- | --- |
| `manifest.json` | 1, 2 | Format version, UTC export time, full-snapshot flag and per-CSV row counts |
| `checkins.csv` | 1, 2 | One row per check-in, including skipped (null) ratings and all time fields |
| `events.csv` | 1, 2 | One row per occurrence, including the event type ID and original metadata JSON |
| `event_types.csv` | 1, 2 | All default and custom types with IDs, labels, display order and archive state |
| `metric_definitions.csv` | 2 | One row per stable check-in column with the current name and five ordered descriptors |
| `backup.json` | 1, 2 | Versioned, restorable copy of all records, event types (v2: and metric definitions) and settings |

`manifest.json` and `backup.json` are UTF-8 JSON. The CSV members are UTF-8 with a header row.
Version 2 only adds `metric_definitions.csv`; every version 1 column, cell meaning and null
encoding is unchanged.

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

Version 2 example:

```json
{
  "format_version": 2,
  "exported_at_utc": "2026-01-02T06:00:00.000Z",
  "full_snapshot": true,
  "row_counts": {
    "checkins": 2,
    "events": 1,
    "event_types": 2,
    "metric_definitions": 3
  }
}
```

`full_snapshot` is always `true`: the archive replaces the entire local state on restore. `row_counts`
gives the number of data rows (excluding the header) in each CSV member. A version 1 manifest has
the same shape without the `metric_definitions` count.

## checkins.csv

Column order is fixed in both versions:

`id, observed_at_utc, local_date, local_time, timezone_id, utc_offset_minutes, mood, energy, libido, created_at_utc, updated_at_utc`

- `id` — stable UUIDv4 for the check-in.
- `observed_at_utc` — the observation instant, `Z`-terminated, millisecond precision.
- `local_date`, `local_time`, `timezone_id`, `utc_offset_minutes` — the recorded local context at the
  time of observation. Travel and daylight-saving transitions never rewrite these unless the user
  explicitly edits the timestamp.
- `mood`, `energy`, `libido` — integers 1–5, or empty when skipped. At least one is non-null. These
  column names are stable metric slot IDs; the user-visible names and descriptors live in
  `metric_definitions.csv` (v2).
- `created_at_utc`, `updated_at_utc` — record audit instants.

## events.csv

Column order is fixed in both versions:

`id, observed_at_utc, local_date, local_time, timezone_id, utc_offset_minutes, event_type_id, metadata_json, created_at_utc, updated_at_utc`

- `id` — stable UUIDv4 for the occurrence.
- `event_type_id` — joins to `event_types.csv.id`. See “Joins” below.
- `metadata_json` — the original metadata JSON, or empty when absent. The first release stores no
  metadata, so this is normally empty.

## event_types.csv

Column order is fixed in both versions:

`id, display_name, sort_order, archived, created_at_utc, updated_at_utc`

- `id` — stable UUIDv4. The six default types use fixed UUIDs shared across installations.
- `display_name` — the current label. Renaming a type preserves its `id` and all occurrence history.
- `sort_order` — display order among the types.
- `archived` — `1` when the type is hidden from capture; its history and identity are retained.

## metric_definitions.csv (version 2)

Column order is fixed:

`metric_id, name, score_1, score_2, score_3, score_4, score_5`

- `metric_id` — the stable slot ID and the matching `checkins.csv` column name: `mood`, `energy` or
  `libido`.
- `name` — the current display name for the slot.
- `score_1` … `score_5` — the current ordered descriptors for ratings 1 through 5.

All three rows are always present, in slot order (`mood`, `energy`, `libido`), even on an empty
install. The definition applies to the entire slot history: a historical `libido` rating of `4`
displayed with the Pain definition below reads as `Severe`. A skipped (empty) rating never joins to
a descriptor.

```
metric_id,name,score_1,score_2,score_3,score_4,score_5
mood,Mood,Very low,Low,Neutral,Good,Excellent
energy,Energy,Exhausted,Low,Moderate,High,Very high
libido,Pain,None,Mild,Moderate,Severe,Extreme
```

## backup.json

Version 2 example:

```json
{
  "format_version": 2,
  "checkins": [ /* records as in checkins.csv */ ],
  "events": [ /* records as in events.csv */ ],
  "event_types": [ /* records as in event_types.csv */ ],
  "metric_definitions": [
    {
      "metric_id": "libido",
      "name": "Pain",
      "descriptors": ["None", "Mild", "Moderate", "Severe", "Extreme"]
    }
  ],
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

In version 2, `metric_definitions` is an array of objects with `metric_id`, `name` and
`descriptors` (five strings ordered by score). It always contains one entry for each of the three
slots. Version 1 had no `metric_definitions` member. Reminder settings are included even before the
reminder scheduler ships, so a restore can replace them atomically with the records.

## Joins

Every occurrence joins to its type by **stable UUID**: `events.event_type_id` → `event_types.id`.
A reader can therefore group occurrences by type and recorded local date without relying on labels,
which may contain commas, quotes or line breaks. Archived types are exported and remain joinable.

In version 2, every non-null rating joins to its slot definition by **stable column name**:
`checkins.csv.<metric_id>` → `metric_definitions.csv.metric_id` (or the matching `backup.json`
object). For a rating `n`, `score_n` / `descriptors[n - 1]` gives the descriptor. This join uses only
archive contents, so analysis tools can label historical observations without the original device.
An empty rating cell is skipped and has no descriptor.

## Privacy

An exported archive leaves app-private storage. Depending on where the user saves it, other apps or
sync services may be able to read it. Save exports somewhere private and delete them when no longer
needed. No export happens without an explicit user action.

## Versioning and restore

`format_version` is `2` for the current release; version `1` is accepted for restore. A restore must
reject any unsupported version and leave local data unchanged.

- **Version 1 payloads** never carried definitions, so restore supplies the frozen version 1 default
  catalog (`Mood`, `Energy`, `Libido` and their original descriptors) regardless of any customizations
  currently on the destination device.
- **Version 2 payloads** require exactly one valid definition for each known slot. Restore validates
  the complete definition set before replacing local data and rejects unknown versions, missing or
  extra slots, invalid labels, duplicate names or IDs and wrong descriptor counts.

Restoring a valid snapshot replaces all records, event types, metric definitions and settings in a
single transaction; restore is implemented in the personal-release milestone.

## Examples

Two synthetic, self-consistent archives are included:

- [`examples/pulse-v1/`](examples/pulse-v1/) — the frozen version 1 layout with no metric definitions.
- [`examples/pulse-v2/`](examples/pulse-v2/) — the current version 2 layout with the `libido` slot
  customized to Pain (`None`, `Mild`, `Moderate`, `Severe`, `Extreme`) and a historical `libido=4`
  that joins to `Severe`.

Examples are shown with LF line endings for readability; the exporter writes CRLF.
