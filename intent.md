---
title: Pulse — Personal Telemetry
type: project
status: planned
created: 2026-12-27
tags:
  - projects
  - android
  - personal-observability
  - quantified-self
---

# Pulse

## Intent

Pulse is a private, offline-first Android application for observing changes in mood, energy, libido, and everyday activity over time.

The goal is to make it easy to collect subjective observations throughout the day and explore patterns over weeks, months, and years without turning personal experience into a performance metric or obligation.

Inspired by the simplicity of pixel journals, daily mood trackers, and the observability conventions of Datadog, Pulse treats subjective ratings as sampled metrics and activities as timestamped events. It combines a quick check-in with a year-in-pixels view, time-of-day trends, and a daily event timeline.

The first release should be useful on its own. It should not depend on Oneiric, a server, an AI model, or a broader personal analytics platform.

## Core principles

- Capture should take less than ten seconds.
- Observations belong to the person who records them.
- All essential functionality works offline.
- Preserve original ratings and event timestamps; compute summaries from them.
- Missing data is not a low score.
- No streaks, achievements, ideal targets, diagnoses, or unsolicited judgments.
- Correlation is not causation.
- Prefer a small reliable tool to a feature-heavy wellness platform.

## Primary workflow

1. Receive a local Android check-in notification.
2. Tap the notification to open a compact capture screen.
3. Rate current mood, energy, and libido on a five-point scale.
4. Save and immediately return to the previous activity.
5. Optionally record events at any time, without supplying ratings.
6. Review the year view, daily rhythms, or a specific day's timeline.

Allow the user to open capture manually at any time. Individual metrics may be skipped, and notifications may be dismissed without penalty.

## Metrics

Collect three independent subjective ratings on a 1–5 ordinal scale.

| Score | Mood | Energy | Libido |
|---:|---|---|---|
| 1 | Very low | Exhausted | Absent |
| 2 | Low | Low | Low |
| 3 | Neutral | Moderate | Moderate |
| 4 | Good | High | High |
| 5 | Excellent | Very high | Very high |

The scales describe the user's present experience, not their worth, health status, or whether a rating is desirable. Libido intensity in particular is not scored as good or bad.

Use unselected controls initially; a displayed default must never silently become a recorded observation. Store skipped ratings as null, not zero.

## Events

Events are timestamped observations independent of check-ins. Provide one-tap buttons for:

- Meal
- Gym / workout
- Ejaculation
- Caffeine
- Nap
- Meditation

The first three are essential; the others are convenient proposed defaults. Permit repeated events, since an event is an occurrence and not a daily checkbox. Offer an undo action and allow editing the timestamp afterward.

Optional later enhancements: event categories, custom event types, brief notes, duration, and additional metadata. Avoid requiring detail during quick capture.

## Interface and visual language

Original brutalist pixel-tracker interface, with an industrial / personal telemetry aesthetic.

- Near-black surfaces and strong contrast.
- Monospaced headings and tabular numbers (e.g. IBM Plex Mono).
- Hard-edged panels and square pixels.
- Compact labels and minimal copy.
- Distinct, ordered color ramps for the three metrics.
- Use neutral gray for missing data and an empty or outlined cell for future dates.
- Avoid relying on color alone: show numeric ratings and textual descriptions in detail views; provide accessible descriptions for calendar cells.
- Large enough touch targets, support for font scaling, and legible contrast.
- Respect Android navigation and accessibility conventions.

Suggested palette, to refine during implementation:

| Purpose | Colors, low to high |
|---|---|
| Mood | #A72B42, #DC7848, #D9BF71, #86A76C, #3FC99A |
| Energy | #303C65, #465C9F, #7C8ECB, #C1C9FF, #E2FF64 |
| Libido | #393343, #71465F, #AD5D87, #DF86B9, #FFB9DF |
| Background | #141414 |
| Missing | #333333 |

Colors for libido represent intensity only. Test contrast and distinguish missing observations from palette colors.

## Main screens

### CAPTURE

The primary screen.

- Three compact five-point rating controls: MOOD, ENERGY, LIBIDO.
- One Save button and clear feedback.
- Optional skip for each metric.
- A grid of instant event buttons, separate from saving ratings.
- Optional clock-based timestamp correction and undo.
- No mandatory notes, onboarding questionnaire, or analytics in the capture path.

### YEAR

A year-in-pixels overview. Each day gets one cell colored by the arithmetic mean of the selected metric's available ratings.

- Switch between mood, energy, and libido.
- Month rows with day-of-month columns; support all valid dates including leap years.
- Show the year, scale legend, and number of days with data for the selected metric.
- Distinguish days with data, past/current days without data, future dates, and nonexistent dates.
- Tap any valid day to inspect its observations.
- Support navigation to previous years.

Conceptual layout:

```text
PULSE_
ANNUAL TELEMETRY / 2026

[ MOOD ] [ ENERGY ] [ LIBIDO ]

     01  05  10  15  20  25  31
JAN  ▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪
FEB  ▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪
...
DEC  ▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪▪

LOW  [1] [2] [3] [4] [5]  HIGH
DAYS LOGGED / ANNUAL AVG
```

On narrow displays, maintain readable cell spacing and allow enlarged interaction or scrolling where necessary.

Additionally have 365 view: a simple grid of 365 unlabeled cells one for each day of the year. They fill with a color representing the average mood, libido, energy of the day - can swap between mood, energy, or libido

### RHYTHM

A chart of average ratings by local time of day across a selected date range.

- Show mood, energy, and libido as separate selectable series.
- Default to the last 30 days; additionally support 7 and 90 days.
- Group observations into configurable time buckets (initially two-hour bins).
- Show sample counts and gaps; do not fabricate interpolated measurements.
- Allow the user to discover time-of-day patterns such as typical afternoon energy declines.

### INSPECT

A day-level view reachable from YEAR.

- Show daily averages and observation counts for each metric.
- Plot actual time-stamped rating samples.
- Overlay meal, exercise, ejaculation, and other events as markers.
- List raw check-ins and event occurrences in chronological order.
- Edit or delete individual entries.
- Show missing values rather than inventing them.

## Notifications

Use on-device notifications rather than remote push services.

- Proposed default: five adjustable local check-in reminders spaced across waking hours, e.g. 09:00, 12:00, 15:00, 18:00, 21:00.
- User can define reminder times, enabled days, and quiet hours, or disable reminders entirely.
- Notification tap should deep-link to CAPTURE.
- Use generic notification text such as "Time for a check-in" to avoid exposing sensitive metrics on the lock screen.
- No penalty for dismissing or missing a prompt.
- Do not create fake observations from missed reminders.
- Handle time zone changes, reboot, disabled notification permission, and OS scheduling constraints.
- Approximate reminders are acceptable; avoid requesting exact-alarm privileges unless a concrete need arises.

## Data model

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

CREATE TABLE events (
    id TEXT PRIMARY KEY NOT NULL,
    observed_at_utc TEXT NOT NULL,
    local_date TEXT NOT NULL,
    local_time TEXT NOT NULL,
    timezone_id TEXT NOT NULL,
    utc_offset_minutes INTEGER NOT NULL,
    event_type TEXT NOT NULL,
    metadata_json TEXT,
    created_at_utc TEXT NOT NULL,
    updated_at_utc TEXT NOT NULL
);
```

Stable UUIDs permit later export, import, deduplication, and integration. Keep UTC timestamps and the local date/time context at the time of observation, so travel and daylight saving transitions do not silently rewrite historical days. Recompute derived time fields when a user edits an observation's timestamp.

### Aggregation semantics

- Daily average = sum of non-null ratings for that metric divided by its non-null observation count that local calendar day.
- If count is zero, the average is null.
- Pixel color uses the continuous daily mean rounded to the nearest whole-number palette category, with half values rounded upward. Show the unrounded mean to one decimal place in inspection.
- Annual average = mean of the available daily means, giving each logged day equal weight; show the number of included days. Do not treat missing days as zero.
- Rhythm chart = arithmetic mean of non-null raw ratings in each selected local-time bucket, with counts. Document that more frequent logging can weight the result toward heavily sampled days.
- Preserve full raw values; summaries are reproducible.
- Ratings are ordinal, so arithmetic averages are a practical descriptive convention, not a precise clinical measurement.

## Technology proposal

Target Android first, beginning with the Galaxy S24.

- Kotlin and Jetpack Compose for the native interface.
- Room / SQLite for local persistence.
- ViewModels and unidirectional UI state.
- Android notification scheduling with the appropriate platform API.
- Compose Canvas or a custom grid for the year view; provide accessible semantic controls.
- A small native chart layer for rhythms and daily timelines.
- Storage Access Framework for user-directed export/import.
- Gradle build and automated unit tests.

Use a normal native Android project rather than requiring Termux at runtime. A temporary Termux prototype is optional, not a prerequisite. The exact minimum SDK, notification mechanism, and chart dependencies should be chosen after checking current Android documentation. Start with the simplest viable architecture; do not introduce a backend or premature plugin framework.

## Privacy and portability

Mood, libido, and sexual activity are sensitive personal information.

- Keep the database in app-private storage.
- No accounts, telemetry, analytics SDKs, remote APIs, or cloud sync in the initial app.
- No INTERNET permission unless a future explicitly approved feature requires it.
- Use generic lock-screen notification text.
- Disable automatic cloud backup of sensitive records unless the user explicitly opts in to an appropriate backup strategy.
- Export raw check-ins and events in JSON and/or CSV, using a versioned format with timestamps and stable IDs.
- Support restoring from a versioned local backup; avoid duplicates and confirm destructive operations.
- Warn that exported files can be read by other apps or synchronized depending on where the user saves them.
- Never include real personal records in Git, tests, screenshots, crash logs, or demo builds.
- Consider optional biometric access control and encrypted portable backups in a later release.

## Release plan

### Milestone 1 — Working capture

- [ ] Initialize native Android repository and build an installable debug APK.
- [ ] Implement local database and repository.
- [ ] Implement CAPTURE screen with optional independent ratings.
- [ ] Add one-tap event logging, undo, and feedback.
- [ ] Add a basic daily record list with edit/delete.
- [ ] Verify records survive app restarts.

### Milestone 2 — Pixel tracker

- [ ] Implement daily and annual aggregation.
- [ ] Build YEAR view with metric selector.
- [ ] Handle leap years, invalid dates, missing data, and future dates.
- [ ] Build basic INSPECT screen with event timeline.
- [ ] Establish the brutalist visual style and accessibility semantics.

### Milestone 3 — Daily rhythm and prompts

- [ ] Implement local notifications and configurable reminders.
- [ ] Open capture from the notification.
- [ ] Respect quiet hours, skipped prompts, and disabled permissions.
- [ ] Build RHYTHM chart and sample-count display.
- [ ] Test timezone changes and daylight saving behavior.

### Milestone 4 — Personal release

- [ ] Implement versioned export and import / restore.
- [ ] Review backup rules, permissions, and sensitive logging.
- [ ] Test completely offline.
- [ ] Test on actual Android hardware for at least one week.
- [ ] Document installation, aggregation rules, privacy, and limitations.
- [ ] Decide on an open-source license before public distribution.

## Acceptance criteria

- Capturing three ratings takes under ten seconds in ordinary use.
- Recording an event requires no rating entry and can be done more than once per day.
- A skipped metric never creates a synthetic value.
- Year pixels match independently calculated daily means.
- Switching metrics updates averages, missing states, and sample counts.
- A day with ratings 1 and 5 displays mean 3; a missing day displays no average.
- A day with mood ratings but no libido ratings appears in MOOD and remains missing in LIBIDO.
- Leap years, timezone travel, and daylight saving transitions have test coverage.
- Notifications do not require a server; declining notification permission does not break manual capture.
- Edits and deletions update derived charts immediately.
- Export/import roundtrip preserves original values, timestamps, and IDs without duplicating records.
- All essential functionality is available in airplane mode after installation.
- No data leaves the device without a deliberate export or explicitly authorized future integration.

## Future direction — Observatory

Pulse is one possible component of a broader personal observability ecosystem.

- **Pulse:** subjective metrics and events.
- **Oneiric:** dream capture and lucid dreaming journal.
- **Observatory:** combined exploratory dashboards.

Eventually, export or locally ingest data from Oneiric, Fitbit / Health Connect, and Pulse into a shared analytics layer. Explore relationships between sleep, dream recall, mood, energy, exercise, and libido with time-series charts and event overlays. Keep sleep-stage estimates and associations clearly qualified; avoid diagnostic or causal claims.

Treat this as a future interoperability goal, not as a requirement of the first release. Pulse should be a complete independent tool.

## Non-goals

- Social networking, public sharing, coaching, or leaderboards.
- Medical diagnosis, treatment recommendations, fertility or libido optimization.
- Automated psychological inference or LLM analysis.
- Cloud backend, account registration, or subscription service.
- Recreating the exact interface of existing mood-tracking apps.
- Building Observatory before Pulse has proven useful in everyday practice.

## Guiding question

Can I notice the rhythms of my own experience with less effort, without making myself feel evaluated by the act of recording them?

