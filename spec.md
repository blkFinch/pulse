# Pulse — Personal Telemetry

A daily score hides changes within the day. Pulse is a private, offline-first Android app for recording mood, energy, and libido as independent samples and everyday activities as timestamped events. A check-in takes under ten seconds. A year of pixels, a time-of-day chart, and a daily timeline let the user examine patterns over weeks, months, and years without turning observation into a performance target or an obligation.

## Goals

- Record present experience in under ten seconds. Allow a partial check-in or a single event.
- Keep observations under the control of the person who records them. Run all essential functions offline.
- Preserve raw ratings and event timestamps. Compute reproducible summaries. Keep missing data distinct from low scores.
- Make it possible to move from a pattern to the observations behind it. Keep associations descriptive. Correlation does not establish causation.
- Ship a small, reliable first release that works independently of Oneiric, a server, an AI model, or a broader analytics platform.

## Non-goals

- Social networking, public sharing, coaching, or leaderboards.
- Medical diagnosis, treatment recommendations, fertility or libido optimization.
- Automated psychological inference or LLM analysis.
- Cloud backend, account registration, or subscription service.
- Recreating the exact interface of existing mood-tracking apps.
- Building Observatory before Pulse has proven useful in everyday practice.
- Streaks, achievements, ideal targets, or unsolicited judgments.
- Event categories, notes, duration, or additional metadata in the first release.
- Termux, a plugin framework, or direct Health Connect or Google Health API access in Pulse.

**Future interoperability**

Pulse is one possible component of a broader personal observability ecosystem.

- **Pulse:** subjective metrics and events.
- **Oneiric:** dream capture and lucid dreaming journal.
- **Observatory:** combined exploratory dashboards.

Start Observatory as a separate local dashboard that reads Pulse exports, selected Obsidian notes, Google Health exports, and eventually Oneiric data. Keep direct Health Connect or Google Health API access optional and outside Pulse.

On each validated full import, replace only Observatory's previous Pulse snapshot so edits and deletions carry through. Use recorded local dates for daily comparisons and UTC instants for elapsed-time questions. Document how overnight sleep and dream records map to a day.

Explore relationships between sleep, dream recall, mood, energy, exercise, and libido with time-series charts and event overlays. Keep sleep-stage estimates and associations clearly qualified. Avoid diagnostic or causal claims.

Treat this as a future interoperability goal, not as a requirement of the first release. Pulse should be a complete independent tool.

## Usage examples

1. **Answer a prompt.** Tap “Time for a check-in”. Select MOOD 4, ENERGY 2, LIBIDO 3. Tap Save. Return immediately to the previous activity.
2. **Skip a metric.** Open CAPTURE manually. Rate mood 1 in the morning and 5 in the evening. Leave libido unselected both times. With no other samples that day, INSPECT shows mood 3.0 and no libido average. YEAR shows the mood pixel in category 3 and the libido pixel as missing.
3. **Log a practice.** Create LBRP on the phone. Tap it twice on a day with several check-ins and once on a day with none. Select LBRP in YEAR. Both layouts mark the same two days. Months reports three occurrences. Tap the second day. INSPECT shows one timestamp and blank ratings.
4. **Check a pattern.** Select ENERGY in RHYTHM for the last 30 days. Compare afternoon averages and sample counts with the morning bins. A gap means there were no samples in that bin.
5. **Ignore a prompt.** Dismiss the notification. No record is created. Manual capture remains available.

## Requirements

**Technology proposal**

Build a native Android APK for personal sideloading on the Galaxy S24. Start with Android 14 (API 34) as the minimum and target the latest stable Android SDK available at implementation time.

- Kotlin and Jetpack Compose for the native interface.
- Room / SQLite behind a repository for local persistence.
- ViewModels and Kotlin Flow for unidirectional UI state.
- Inexact AlarmManager reminders. Rebuild the local schedule after reboot or clock and time zone changes. Recheck quiet hours before posting a delayed reminder.
- Compose Canvas or a custom grid for the year view; provide accessible semantic controls.
- A small native chart layer for rhythms and daily timelines.
- Storage Access Framework for user-directed export/import.
- Gradle wrapper, automated unit tests, and on-device database migration tests.

Keep the first build simple. Skip Termux, a backend, and a plugin framework.

**Interface and visual language**

Keep the brutalist pixel-tracker aesthetic, drawing on the simplicity of pixel journals and the observability conventions of Datadog. A separate design-system PR will define typography, color palettes, spacing, component styling, reference mockups, and visual acceptance criteria. Once available, `design/DESIGN.md` will be the authoritative visual specification.

- Distinguish the three metrics, missing observations, and future dates. Colors for libido represent intensity only.
- Avoid relying on color alone: show numeric ratings and textual descriptions in detail views; provide accessible descriptions for calendar cells.
- Large enough touch targets, support for font scaling, and legible contrast.
- Respect Android navigation and accessibility conventions.

### Capture

CAPTURE is the primary screen. Keep it compact. Open it manually on Today at any time or from a local notification. After a successful manual save, clear the draft and refresh Today. After a successful notification save, return immediately to the previous activity.

- Three compact five-point rating controls in stable slot order, labeled with their current names.
- Provide one Save button with clear feedback. Disable it whenever no metric is selected.
- Build the button grid from active event types in the user's chosen order. Each tap logs an event immediately, even when Save is disabled, and leaves unsaved ratings untouched.
- Manage types in Settings → Event types alongside Metrics, even if every type is archived. Keep management out of both capture forms.
- After an event commits, show its name, local time and contextual Undo for that occurrence. Correct timestamps in Inspect.
- No mandatory notes, onboarding questionnaire, or analytics in the capture path.

Collect three independent subjective ratings on a 1–5 ordinal scale.

| Score | Mood | Energy | Libido |
|---:|---|---|---|
| 1 | Very low | Exhausted | Absent |
| 2 | Low | Low | Low |
| 3 | Neutral | Moderate | Moderate |
| 4 | Good | High | High |
| 5 | Excellent | Very high | Very high |

The scales describe the user's present experience, not their worth, health status, or whether a rating is desirable. Libido intensity in particular is not scored as good or bad.

Start with all controls unselected. The user can skip any metric by leaving it unselected. Store skipped ratings as null, never as zero or a default score.

### Configurable metrics

The table above defines the three factory scales. Settings → Metrics lets the user change each name and all five descriptors or reset one complete slot. Names must be unique across slots after trimming, NFC normalization and locale-independent lowercase comparison. Limit names to 16 Unicode code points and descriptors to 32 after trimming and normalization. Require nonblank single-line labels.

Before saving or resetting a changed definition for a slot with any recorded rating, warn that past records will display the new labels and require confirmation. Cancellation preserves the definition. Preserve every observation field, slot ID, palette and score position. Store one current definition per slot across restarts and signed updates. All screens and accessibility descriptions use these definitions, including historical views. Keep configuration outside quick capture and support enlarged text and TalkBack.

### Event types

Events are timestamped observations independent of check-ins. Start with one-tap buttons for the following event types.

- Meal
- Gym / workout
- Ejaculation
- Caffeine
- Nap
- Meditation

Each tap records a separate occurrence, even on the same day. Offer undo and allow timestamp corrections afterward.

In the first release, let the user create, rename, reorder, archive, and reactivate event types on the phone. All six defaults can be renamed and archived just like custom types. Display names must be unique among active types, including when a type is reactivated.

Archiving hides the button from CAPTURE and preserves the type and its history in YEAR, INSPECT, and exports.

For example, the user can add LBRP once, log each practice with one tap, then select LBRP in YEAR to see the days it was recorded. This requires no code change or APK update.

Defer categories, notes, duration, and additional metadata. Keep quick capture free of required details.

### Year view

YEAR opens in Compact on a fresh start. Both layouts keep year navigation, Metrics / Events and individual selection, including archived event types. Switching layout preserves year, mode, metric, event type and selected date.

- **Compact** fills left to right from January 1 with 365 or 366 unlabeled chronological pixels. Prioritize seeing the whole grid in portrait. Omit the legend, repeated selection heading and annual statistics in both modes. Offer “Show months”.
- **Months** fits January through December across the portrait width with days 1–31 down the side. Allow vertical scrolling. Include the legend and summary for the current selection. Offer “Compact view”.
- **Metrics** color each date by its selected metric’s daily mean. Months shows included days and annual mean.
- **Events** use count categories 1, 2, 3, 4 and 5+. Months shows distinct days and exact total occurrences. A blank past day means no occurrence was logged. Whether the activity happened is unknown.

Distinguish recorded, missing and future dates. Leave impossible dates empty and inaccessible. Give valid cells accessible date and value or state descriptions. Tap a date or use full-size day controls and Open day to inspect it. Preserve readability and allow vertical scrolling.

### Today summary

Keep Daily records in the daily summary, accessible even without observations. Keep expandable check-in and event history independent. Opening details must preserve unsaved ratings.

### Today preview

On Today, keep the daily means and sample squares above a compact 24-hour chart of today's individual ratings at their recorded local times. Mark the current time. A skipped metric has no point. Keep the chart separate from the history toggle. Tap it to open Rhythm and preserve any draft on return. Notification capture opens directly to the form without the summary or plot.

### Rhythm

RHYTHM charts average ratings by local time of day across a selected date range.

- Show mood, energy, and libido as separate selectable series.
- Default to the last 30 local calendar days. Also offer 7 and 90 days. Each range includes the current partial day.
- Group samples by recorded local time in 1-, 2-, or 4-hour buckets, defaulting to 2 hours. Align buckets to local midnight. For example, the first two-hour bucket runs from 00:00 up to but excluding 02:00.
- Show sample counts and gaps; do not fabricate interpolated measurements.
- Allow the user to discover time-of-day patterns such as typical afternoon energy declines.

### Inspect

INSPECT is the single detailed daily view. Today opens the current local date without a type filter. Year opens the selected date, passing the type ID only in Events mode. Support previous and next day, timestamp correction and confirmed deletion. Both system and visible Back restore the source tab, selections, scroll and any Today draft and history expansion, including after configuration changes and activity recreation.

- Show daily averages and observation counts for each metric.
- Plot actual time-stamped rating samples.
- Overlay all recorded events as markers. When opened from YEAR in Events mode, highlight the selected type and show its count and timestamps even on days without ratings.
- List raw check-ins and event occurrences in chronological order.
- Edit or delete individual entries.
- Show missing values rather than inventing them.
- Update derived charts immediately after an edit or deletion.

### Notifications

Use on-device notifications rather than remote push services.

- Schedule reminders daily at 09:00, 12:00, 15:00, 18:00, and 21:00 local time by default.
- Let the user configure reminder times, enabled days, and quiet hours, or disable reminders entirely.
- Notification tap should deep-link to CAPTURE.
- Use generic notification text such as "Time for a check-in" to avoid exposing sensitive metrics on the lock screen.
- No penalty for dismissing or missing a prompt.
- Do not create fake observations from missed reminders.
- Handle time zone changes, reboot, disabled notification permission, and OS scheduling constraints.
- Approximate reminders are acceptable; avoid requesting exact-alarm privileges unless a concrete need arises.

### Data model and aggregation semantics

Prefer a local SQLite database with Room. The following schema is conceptual and should be implemented with migrations and validation.

```sql
CREATE TABLE checkins (
    id TEXT PRIMARY KEY NOT NULL,
    observed_at_utc TEXT NOT NULL,
    local_date TEXT NOT NULL,
    local_time TEXT NOT NULL,
    timezone_id TEXT NOT NULL,
    utc_offset_minutes INTEGER NOT NULL,
    mood INTEGER CHECK (mood BETWEEN 1 AND 5),
    energy INTEGER CHECK (energy BETWEEN 1 AND 5),
    libido INTEGER CHECK (libido BETWEEN 1 AND 5),
    created_at_utc TEXT NOT NULL,
    updated_at_utc TEXT NOT NULL,
    CHECK (mood IS NOT NULL OR energy IS NOT NULL OR libido IS NOT NULL)
);

CREATE TABLE event_types (
    id TEXT PRIMARY KEY NOT NULL,
    display_name TEXT NOT NULL,
    sort_order INTEGER NOT NULL,
    archived INTEGER NOT NULL DEFAULT 0 CHECK (archived IN (0, 1)),
    created_at_utc TEXT NOT NULL,
    updated_at_utc TEXT NOT NULL
);

CREATE TABLE events (
    id TEXT PRIMARY KEY NOT NULL,
    observed_at_utc TEXT NOT NULL,
    local_date TEXT NOT NULL,
    local_time TEXT NOT NULL,
    timezone_id TEXT NOT NULL,
    utc_offset_minutes INTEGER NOT NULL,
    event_type_id TEXT NOT NULL REFERENCES event_types(id) ON DELETE RESTRICT,
    metadata_json TEXT,
    created_at_utc TEXT NOT NULL,
    updated_at_utc TEXT NOT NULL
);

CREATE INDEX events_by_type_and_date ON events(event_type_id, local_date);
```

Generate UUIDv4 IDs for new check-ins, event occurrences, and custom event types. Seed the six default event types once with fixed UUIDs shared across installations. Renaming a type changes its display name everywhere while preserving its ID and the identity and timestamps of every occurrence.

Stable UUIDs permit later export, import, deduplication, and integration. Keep UTC timestamps and the local date/time context at the time of observation, so travel and daylight saving transitions do not silently rewrite historical days. Recompute derived time fields when a user edits an observation's timestamp.

#### Aggregation semantics

- Daily average = sum of non-null ratings for that metric divided by its non-null observation count that local calendar day.
- If count is zero, the average is null.
- Metric pixels use the daily mean rounded to the nearest whole-number palette category, with half values rounded upward. Show the mean to one decimal place in INSPECT.
- Event pixels count occurrences grouped by `event_type_id` and recorded `local_date`. Count directly from events so multiple check-ins cannot inflate the total and days without ratings still appear.
- Annual average = mean of the unrounded daily means, giving each logged day equal weight. Exclude missing days. In YEAR’s Months layout, display the annual average to one decimal place and show the number of included days.
- Rhythm chart = arithmetic mean of non-null raw ratings in each selected local-time bucket, with counts. Document that more frequent logging can weight the result toward heavily sampled days.
- Preserve full raw values; summaries are reproducible.
- Ratings are ordinal, so arithmetic averages are a practical descriptive convention, not a precise clinical measurement.

#### Personal installation and updates

Use debug builds for development with synthetic records. Before recording personal data, choose a permanent application ID and sign a release APK with a dedicated key. Back up the keystore and its credentials securely outside the repository. Keep the application ID and signing key stable and increment the version code for each update.

Track Room schema versions in Git. Test migrations with synthetic records and verify that installing an update in place preserves them. Never fall back to deleting the database when a migration is missing.

### Export and restore

Let the user save a single ZIP through the Android file picker. Generate every file from the same consistent snapshot. The export format is the public interface for future analysis tools and has its own version independent of the Room schema.

| File | Contents |
|---|---|
| `manifest.json` | Format version, UTC export time, full snapshot indicator, and row counts for each CSV |
| `checkins.csv` | One row per check-in, including skipped ratings and all time fields |
| `events.csv` | One row per occurrence, including the event type ID and original metadata JSON |
| `event_types.csv` | All default and custom types with IDs, labels, display order, and archive status |
| `metric_definitions.csv` (v2) | One row per stable check-in column with current name and five ordered descriptors |
| `backup.json` | Current metric definitions (v2) and versioned, restorable copy of all records, event types, and user settings, including reminder preferences |

Export every stored field of the three tables, including UUIDs, creation and update times, UTC observation times, local dates and times, zone IDs, and offsets where applicable. Preserve raw values at their original precision. Derived summaries can be recomputed.

Document the format alongside the app with synthetic examples. Use UTF-8 CSV with a header row, standard quoting for commas, quotes and line breaks, and empty fields for nulls. Use ISO 8601 dates and times, `Z` for UTC instants, and signed minutes for offsets. Document column meanings, rating scales, and the join from `events.event_type_id` to `event_types.id`.

For v1 restores, replace destination definitions with the original defaults. Require a complete valid definition set in v2 and replace it in the same transaction as observations.

Restore the full snapshot from `backup.json`. Validate the format version, IDs, references, and values, then ask the user to explicitly confirm replacement of all local records, event types, and settings. Apply the replacement atomically. Any failure or cancellation leaves local data unchanged. Repeated restores must not duplicate records or default types. Defer merging snapshots to a later release.

### Privacy

Mood, libido, and sexual activity are sensitive personal information.

- Keep the database in app-private storage.
- No accounts, telemetry, analytics SDKs, remote APIs, or cloud sync in the initial app.
- No INTERNET permission unless a future explicitly approved feature requires it.
- Use generic lock-screen notification text.
- Disable automatic cloud backup and explicitly exclude sensitive records from device-to-device transfers by default.
- Warn that exported files can be read by other apps or synchronized depending on where the user saves them.
- Never include real personal records in Git, tests, screenshots, crash logs, or demo builds.
- Consider optional biometric access control and encrypted portable backups in a later release.

## Milestones

A milestone is complete when every exit criterion for that milestone is met. The acceptance criteria below apply to the complete first release.

### Milestone 1 — Working capture

**Exit criteria**

- [ ] Initialize native Android repository and build an installable debug APK.
- [ ] Implement the database and repository, track the initial Room schema, and configure backup and transfer exclusions.
- [ ] Implement CAPTURE screen with optional independent ratings.
- [ ] Seed default event types and support creating, renaming, reordering, archiving, and reactivating types.
- [ ] Add one-tap event logging, undo, and feedback.
- [ ] Add a basic daily record list with edit/delete.
- [ ] Implement the first full CSV and JSON export, document its format, and verify it against synthetic records.
- [ ] Set up release signing and a secure key backup before personal use.
- [ ] Verify records survive restarts and an in-place signed APK update.

### Milestone 2 — Pixel tracker

**Exit criteria**

- [ ] Implement daily and annual aggregation.
- [ ] Build both YEAR layouts with metric and event selectors. Show legends and annual totals in Months.
- [ ] Handle leap years, invalid dates, missing data, and future dates.
- [ ] Open the same INSPECT timeline from Today and Year and restore the originating screen on Back.
- [ ] Establish the brutalist visual style and accessibility semantics.

### Milestone 3 — Daily rhythm and prompts

**Exit criteria**

- [ ] Implement local notifications and configurable reminders.
- [ ] Open capture from the notification.
- [ ] Respect quiet hours, skipped prompts, and disabled permissions.
- [ ] Build RHYTHM chart and sample-count display.
- [ ] Test timezone changes and daylight saving behavior.

### Milestone 4 — Personal release

**Exit criteria**

- [ ] Implement JSON restore and test export, repeated restore, and migration from earlier released schemas.
- [ ] Review backup rules, permissions, and sensitive logging.
- [ ] Test completely offline.
- [ ] Test on actual Android hardware for at least one week.
- [ ] Document installation, aggregation rules, privacy, and limitations.
- [ ] Decide on an open-source license before public distribution.

### Acceptance criteria

- Capturing three ratings takes under ten seconds in ordinary use.
- With all ratings unselected, Save is disabled and event logging still works. Select only mood, log another event, then save. Mood retains its selected value and the other two ratings are null.
- Every default can be renamed and archived. Creating, renaming, or reactivating a type cannot produce duplicate active names.
- Create LBRP on the phone. Log it twice on a day with several check-ins and once on a day without any. Both YEAR layouts mark the same two dates. Months reports two days and three occurrences. INSPECT shows each timestamp and leaves missing ratings blank.
- Rename and archive LBRP. Its button disappears, its history remains available under the same ID, and reactivation restores the button.
- Log six occurrences of one type on a single day. Both YEAR layouts show the 5+ category and announce six occurrences. Months totals all six.
- Year pixels match independently calculated daily means.
- Switching metrics updates averages, missing states, and sample counts.
- A day with ratings 1 and 5 displays a mean of 3.0 in INSPECT. If it is the only logged day for that metric, YEAR’s Months layout shows an annual average of 3.0. A missing day displays no average.
- A day with mood ratings but no libido ratings appears in MOOD and remains missing in LIBIDO.
- With two-hour buckets, RHYTHM groups 01:59 and 02:00 into separate buckets. All three date ranges include samples recorded so far today.
- Leap years, timezone travel, and daylight saving transitions have test coverage.
- Notifications do not require a server; declining notification permission does not break manual capture.
- Edits and deletions update derived charts immediately.
- CSV row counts match the snapshot. An independent reader can join every occurrence to its type and reproduce daily counts and metric means, including nulls, archived types, and labels containing commas or quotes.
- After a confirmed restore, local records absent from the snapshot are gone and settings match the backup. Restoring the same JSON backup twice preserves values, timestamps, IDs, metadata, event types, and settings without duplicates. Invalid, cancelled, or failed restores leave existing data unchanged.
- An in-place signed APK update with a Room migration preserves all existing observations and event type references.
- All essential functionality is available in airplane mode after installation.
- No data leaves the device without a deliberate export or explicitly authorized future integration.

## Open questions

- **Event types.** Which fixed UUIDs identify the six defaults?
- **Inspect.** Which time zone applies when correcting a timestamp after travel? How should the user distinguish the two occurrences of a repeated local time during a daylight saving transition?
- **Notifications.** What quiet hours, if any, apply by default? When should a delayed reminder outside quiet hours be dropped? How should the schedule handle skipped or repeated local times?
- **Data model.** What precision and validation rules apply to stored timestamps?
- **Export and restore.** What are the exact JSON structures and initial format versions? How are unsupported versions handled?
- **Personal release.** Which permanent application ID will be used before recording personal data? Which open-source license will apply before public distribution?

## Glossary

| Term | Meaning |
|---|---|
| Check-in | One timestamped record with at least one of mood, energy, or libido selected. |
| Sample | One non-null rating for one metric in a check-in. |
| Ordinal scale | Ordered categories from 1 to 5. Equal numerical steps need not represent equal changes in experience. |
| Missing | No recorded value for the selected metric. A blank past event day means no occurrence was logged. Whether the activity happened is unknown. |
| Event type | A named activity with a stable UUID, display order, and archive state. |
| Occurrence | One timestamped event of one type. Repeated taps create separate occurrences. |
| LBRP | Example of a practice the user can add as a custom event type. |
| Recorded local day | The calendar date at the place and time of observation, stored as `local_date`. |
| Logged day | A recorded local day with at least one sample of the selected metric or one occurrence of the selected event type, depending on YEAR mode. |
| Pixel | One day in YEAR. Its shade represents a rounded daily mean or an occurrence count. |
| Time bucket | A local time-of-day interval used to group samples across the selected dates in RHYTHM. |
| Full snapshot | All records, event types, and settings captured at one consistent point for export. |
