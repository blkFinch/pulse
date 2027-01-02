# Pulse implementation plan

[Intent](intent.md) explains the product goals. [spec.md](spec.md) is the source of truth for product behavior, data, privacy, and acceptance criteria. The native UI follows [design/DESIGN.md](design/DESIGN.md), [design/components.md](design/components.md), and [design/tokens.json](design/tokens.json). Use [the prototype](design/prototypes/pulse.html) for visual comparison and [the review rubric](design/review-rubric.md) for device review. Prototype storage, sample records, inline event creation, and navigation do not define Android behavior.

## Product outcome

Build a private, offline-first Android app for a Galaxy S24. The user can independently record nullable mood, energy, and libido ratings or repeated timestamped events, inspect the records over time, and export a full snapshot. Missing data stays distinct from low ratings. LBRP can be added on the phone and shown by day without an APK update.

## Shared implementation decisions

- Use Today, Year, and Rhythm as the main destinations. Today contains manual capture. A notification opens the same empty capture form without Today summaries. Manual save clears the draft and refreshes Today. A notification-originated save returns to the activity that was open before the notification.
- Use Kotlin, Compose, Room/SQLite, repository-backed ViewModels and Flow. Derive summaries from stored raw rows.
- Use min SDK 34 and the latest stable compile/target SDK. Choose the permanent application ID before personal records exist.
- Store UTC instant, recorded local date/time, zone ID and offset together. Keep event type UUIDs stable and seed the six defaults once with fixed UUID constants.
- Keep reminder preferences in local settings data so restore can replace them atomically with records. Room schema version and export format version are separate.
- Milestone 1 includes custom event type management and full CSV export. Export one SAF ZIP containing `manifest.json`, `checkins.csv`, `events.csv`, `event_types.csv`, and versioned `backup.json`.
- Keep the first release offline with no INTERNET permission, backend, cloud sync, telemetry, account, analytics, health API integration or LLM.

## Delivery order

Follow the [Milestone 1 implementation steps](plans/01-working-capture.md). Merge numbered steps in order within each milestone.

| Milestone | Pull requests | Exit evidence |
| --- | --- | --- |
| [1 · Working capture](plans/01-working-capture.md) | 1.1 shell → 1.2 storage → 1.3 capture → [1.3.1 visual refinement](plans/01-working-capture.md#131-today-and-capture-visual-refinement) → 1.4 events and edits → 1.5 export → 1.6 signed upgrade | Installable APK, durable synthetic records and independently readable export |
| 2 · Pixel tracker | 2.1 aggregation (complete) → [1.7 Configurable metrics](plans/01-7-configurable-metrics.md) → 2.2 Year → 2.3 Inspect (2.1–2.3 complete) → [2.4 UI refinement and navigation consolidation](plans/02-4-ui-refinement.md) | Both origins restore state after Inspect, both grids agree and Months reports totals |
| 3 · Rhythm and reminders | 3.1 Rhythm → [3.1.1 Today preview](#311-today-rhythm-preview) → 3.2 reminders | Raw bucket counts and timed notification capture on S24 |
| 4 · Personal release | 4.1 restore → 4.2 release checks | Atomic replacement, offline use and a week on device |

Use the proposed namespace `com.blkfinch.pulse`. Kotlin paths below start at `app/src/main/java/com/blkfinch/pulse/`. Prefix test filenames with `app/src/test/java/com/blkfinch/pulse/` for JVM tests and `app/src/androidTest/java/com/blkfinch/pulse/` for device tests. Brace lists expand to individual files.

### Verification

**GitHub Actions is the primary verification environment for Pulse.** The [CI.1 setup plan](plans/ci.md) defines the Android CI workflow on a standard GitHub-hosted Linux runner. Open implementation PRs as drafts so CI can run. Before marking a PR ready, verify that Android CI passed on the latest revision and link the run in the PR. While CI setup is pending, record the missing check and keep the PR in draft.

The workflow runs the following command from the repository root. Local builds are optional. If the Windows sandbox blocks Gradle, use the PR workflow and skip manual toolchain setup.

~~~sh
./gradlew --no-daemon --stacktrace :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleDebugAndroidTest
~~~

The last task compiles the instrumentation APK. For database, platform and UI changes, also run the device tests on a connected device or emulator.

~~~powershell
.\gradlew.bat :app:connectedDebugAndroidTest
~~~

Keep the PR in draft while required device checks are pending. Use the S24 for capture timing, notification behavior, accessibility, and signed upgrade checks. Record the device, OS, viewport, font scale, and checks run in the PR. Use synthetic data for all verification.

## Contracts to establish first

- **Write and observe.** Compose emits actions to a screen ViewModel. The ViewModel validates the draft and calls `PulseRepository`. Room is the source of persisted state. DAO Flows feed the repository and screen state after commit. Mutations report success only after commit. Show a concise error and keep actionable input if a write fails.
- **Record identity.** Use UUIDv4 for new records and custom event types. Assign six fixed seed UUIDs once in source and pin them in a test. Allow rename and archive on seeded types. Preserve IDs on edit, rename, archive, and restore. Apply active-name uniqueness on create, rename, and reactivation using a trimmed, locale-independent lowercase key. Reject blank names. Use a nullable unique active key so archived types can retain their names.
- **Observation time.** Store the UTC instant and the recorded local date, time, IANA zone, and signed offset together. Use millisecond precision and ISO 8601 in exports. Read the clock once per record. Day views group by the stored local date. Timelines order by UTC instant with ID as a stable tie-breaker. Edit in the record's original zone, reject nonexistent spring-forward times with a correction hint, and require an explicit offset for ambiguous fall-back times. Show both offsets where repeated local labels would otherwise be indistinguishable.
- **Snapshot consistency.** Keep records, event types, and user settings in Room. Export one transactional read. Restore one transactional replacement, then refresh externally scheduled reminders after commit. Replacing tables and preferences in separate stores was considered. A crash between those writes could leave mixed data and settings. Keep the data transaction together and reconcile alarms on startup so a scheduling failure can recover independently.

For UI changes, attach ordinary and edge-state renders. Check narrow widths, large text, visible focus, system insets and TalkBack against the rubric. Keep Save, Undo and alternatives to precision gestures reachable.

## Milestone 2 — Year and Inspect

### 2.1 Aggregations

After M1.6, add `domain/YearSummary.kt` and extend `data/{PulseDao,PulseRepository}.kt` with observable date-range queries.

Reuse M1.3’s `domain/DailyAggregation.kt` for each metric’s daily mean and count. Average the unrounded means of days with samples, giving each such day equal weight. Round half up to the nearest integer only for the pixel category. Count events directly by event type and recorded local date. A past event day without records is blank, with no claim the event did not happen.

In `YearSummaryTest.kt`, reuse the M1.3 fixture. Expect an annual Mood mean of 3.0 and no Libido mean. Add a second day with one Mood 5 and expect 4.0 annually. An event-only leap day leaves that average unchanged. Separately verify that a daily mean of 2.5 produces pixel category 3 while the annual mean for that day alone remains 2.5.

### 2.2 Year (completed baseline before 2.4)

Depend on 1.7. Resolve selector, legend and accessible cell text by slot ID. Test Pain after a rename with identical pixel categories and counts.

Feed M2.1 summaries into `ui/year/{YearScreen,YearViewModel}.kt` and expose Year in `ui/PulseNav.kt`. Show included days and annual mean to one decimal for metrics, distinct days and exact occurrences for events.

Implement year navigation, Metrics/Events mode, metric or active/archived type selector, Months/Compact layout, legend and totals. Preserve year and selection across layout switches. Months is 12 rows by up to 31 days with impossible dates absent. Compact is Jan 1 onward in 14 columns with 365/366 days. Missing is slashed gray, future is dark recess, invalid is absent. Provide full-size date navigation and Open day action.

Switch from Mood to missing Libido and verify the mean, count and pixel state all change. Add `YearViewModelTest.kt` and device test `YearScreenTest.kt` for selection, exact totals, leap day, missing/future/invalid/rating-1 distinction, and accessible date/value labels.

### 2.3 Inspect (completed baseline before 2.4)

Show current names and descriptors in summaries, samples, editing and semantics. Test a historical Pain rating and a missing rating.

Add `ui/inspect/{InspectScreen,InspectViewModel}.kt` and wire `ui/PulseNav.kt` to pass the M2.2 date and optional type ID. Reuse M1.4 editing and deletion.

Open Inspect from valid Year dates. Show daily averages/counts, discrete rating samples, a separate event lane, and all raw entries oldest first. Carry selected event type from Year and highlight it with shape and label. Keep coincident entries independently reachable and show event-only days. Edit/delete updates derived data immediately. Back restores Year selection and scroll.

In device test `YearInspectTest.kt`, log LBRP twice on a day with several check-ins and once on an event-only day. Expect two days and three occurrences in both layouts, exact times and blank ratings on the second day. Rename and archive the type, verify history by ID, then reactivate it. In a separate fixture verify six events show 5+ and total six in both layouts. Check Back restores scroll. In `InspectViewModelTest.kt` verify moving or deleting a sample updates both affected dates.

**Proof** — Run both shared checks. Exercise both layouts on leap-year fixtures and inspect event-only dates.

### 2.4 UI refinement and navigation consolidation

After 2.3 and PR #28, follow the [2.4 implementation plan](plans/02-4-ui-refinement.md). Move event management to Settings and open Inspect from the Today summary. Restore either origin on Back. Default to Compact with a secondary layout action. Transpose Months to twelve columns and keep legends and annual totals there alone. These requirements supersede the 2.2 grid orientation and 2.2–2.3 expectations for visible totals in both layouts.

Require navigation and recreation regressions, identical day data across layouts and S24 accessibility and fit evidence before 3.1.

## Milestone 3 — Rhythm and reminders

### 3.1 Rhythm

Use current definitions for series labels, readings and accessibility, including the Today preview. Test a renamed series retains its shape, counts and bucket values.

After M2.4, add `domain/RhythmSummary.kt` and `ui/rhythm/{RhythmScreen,RhythmViewModel,RhythmPlot}.kt`. Connect the recorded-date query to `ui/PulseNav.kt` through Rhythm’s ViewModel.

Use 7/30/90 local calendar days including today so far, default 30. Use midnight-aligned 1/2/4-hour buckets, default 2, start-inclusive/end-exclusive. Average each metric’s own non-null raw samples and show sample count. Keep axes fixed at 1–5 and 00–24. All series begin visible. At least one remains visible. Encode Mood/Energy/Libido with circle/square/diamond across curve, legend, cursor and readings.

Render every populated bucket with a marker. Curves are visual guides only. Use monotone PCHIP through uninterrupted runs, straight segment for two points, one marker for one, break at missing buckets and midnight. Cursor and step buttons select buckets and read actual means/counts, never estimate from curve height. Say days with more samples weigh more.

Add `RhythmAggregationTest.kt` for 01:59 versus 02:00 in separate two-hour bins, today in every range, and 1, 5, 5 across two days in one bin yielding 3.7 from three samples. Edit and delete samples and check the displayed counts immediately. Add device test `RhythmChartTest.kt` for one/two/many points, no overshoot, breaks, fixed axes, series toggles and accessible stepped readings.

**Shared renderer for 3.1 and 3.1.1.** Add `ui/rhythm/RhythmPlotModel.kt` for immutable per-metric runs of points (local minute, score, stable key) and an optional current-minute guide. Let the caller supply tick density, selection and interaction. Keep Room, bucket math, navigation and gestures out of the drawing code. Map each populated bucket to its midpoint and unrounded mean in `RhythmViewModel`. Keep counts and cursor labels in the full screen. Reuse the series colors and marker shapes from [the component guide](design/components.md#rhythm). Rating pixels use separate palette tokens.

In JVM `RhythmPlotModelTest.kt`, verify a missing middle bucket splits a run and 00–02 maps to minute 60. In `RhythmChartTest.kt`, verify a hidden series disappears from the plot and readings together. Land this API before 3.1.1 changes `ui/PulseNav.kt`.

### 3.1.1 Today Rhythm preview

After 3.1, ship one Today-only UI PR before 3.2. Use the [compact layout reference](plans/references/today-rhythm.png) for hierarchy. The image predates the Mood palette update. Follow current tokens, marker shapes and stored samples for values and colors.

1. **Prepare raw points.** Add `domain/TodayRhythm.kt` and extend `ui/today/TodayViewModel.kt`. Use the same recorded-date check-ins as the averages. Emit one point per non-null score at its recorded local time, preserving fractional minutes and record IDs. Exclude events. Recompute on saves, edits, deletes and local date changes. Use the existing clock for a faint dashed current-time guide. Never shift observations when the clock changes.
2. **Reuse the plot.** Add `ui/today/TodayRhythmPreview.kt`. Feed the shared renderer today's points directly. Bucketing would hide repeated check-ins and misplace points. Keep 00–24 and 1–5 axes. Use the 3.1 curve rules within each metric, splitting on a skipped rating or non-increasing local time, including a repeated DST hour. Preserve coincident records in accessible history. Never extend lines beyond observed endpoints. Show a lone marker for one score. With no ratings omit the plot, keep the empty summary and expose event history.
3. **Fit Today.** In `ui/today/TodayScreen.kt`, compact the three one-decimal readings and retain aligned history pixels. Add series keys beside metric labels. Place the preview below the pixels and above the count/time toggle. Keep the folder baseline, divider below the toggle and full-width swatches from [1.3.1](plans/01-working-capture.md#131-today-and-capture-visual-refinement). Aim to fit through Save on the S24 at default scale with system bars and collapsed history. Reduce plot height and tick density first. Allow scrolling for large text, extra rows and compact windows. Preserve 48 dp targets and readable labels.
4. **Route one tap.** In `ui/PulseNav.kt`, use the existing Rhythm destination. Give the preview one accessible “Open Rhythm” action and a spoken summary with per-metric counts. Leave detailed readings in history. No preview scrubbing or series toggles. Back restores Today’s draft and scroll position. Keep `CaptureForm` and dedicated `CaptureScreen` free of the preview.

**Proof.** Add JVM `TodayRhythmTest.kt` with Mood 1 at 08:05 and 5 at 08:45. Expect two markers on Today and one 3.0 bucket with count 2 on two-hour Rhythm. Cover a skipped middle value, repeated local times, a single point, an event-only day and rollover. Add device `TodayRhythmPreviewTest.kt` for save/refresh, empty and partial days, a moving time guide, tap/Back with an unsaved rating, independent history expansion and TalkBack action. Extend `ui/capture/CaptureActivityEntryTest.kt` to assert no preview on dedicated entry.

For both PRs run [shared verification](#verification) including `:app:connectedDebugAndroidTest` on API 34. Confirm the named tests executed. For 3.1.1 attach S24 screenshots with synthetic records at default and enlarged font scales, record viewport and OS, and time three ratings plus Save against the ten-second target.

### 3.2 Reminders

Add `notifications/{ReminderRules,ReminderScheduler,ReminderReceiver,ScheduleResetReceiver}.kt` and `ui/settings/ReminderSettings.kt`. Extend `ui/settings/SettingsScreen.kt`, `PulseApplication.kt` and `app/src/main/AndroidManifest.xml`. Schedule the next slot at startup and on preference changes. Route taps directly to M1.3’s `CaptureActivity`.

Use inexact AlarmManager at 09:00, 12:00, 15:00, 18:00 and 21:00 local time by default. Add configurable times/days, quiet hours and off. Use generic lock-screen text and deep-link to empty Capture. Rebuild after reboot, clock and time-zone changes. Recheck quiet hours at delivery and drop delayed alarms during quiet hours. Never backfill missed prompts. Permission denial leaves manual capture working. Never request exact-alarm privilege.

Proposed defaults leave quiet hours unset, skip nonexistent local slots and use the earlier offset for repeated slots. Drop deliveries over 60 minutes late. Recheck permission and current settings before posting. Dismissal creates no record.

On every alarm, `ReminderReceiver` loads current settings and asks `ReminderScheduler` to replace the pending one-shot alarm before deciding whether to post. Select the first eligible slot strictly after the current time, skipping disabled days and quiet hours. Use one stable PendingIntent identity so repeated scheduling replaces the same alarm. Cancel it if reminders are off or no slot is eligible. Suppressing a quiet, late or permission-denied delivery must leave the next eligible alarm scheduled.

In `ReminderSchedulerTest.kt`, advance a fake clock without reopening Pulse. Post at 09:00, then deliver the noon alarm at 12:15 during quiet hours of 12:10–13:00. Expect no noon post and exactly one alarm pending for 15:00. Fire it and verify exactly one 15:00 post and one pending 18:00 alarm. Deliver that alarm at 19:01 and verify no post and one pending 21:00 alarm. Also cover reset events, overnight quiet hours, disabled days, DST and the 60-minute cutoff.

Device test `ReminderEntryTest.kt` covers denial, dismissal and the actual notification route. On S24 verify generic text, reboot recovery and three ratings plus Save returning to the prior activity in under ten seconds.

## Milestone 4 — Restore and release

### 4.1 Restore

Apply the [1.7 snapshot contract](plans/01-7-configurable-metrics.md). Device-test v1 over custom slots, repeated v2 restore, invalid definitions and rollback after an injected failure, comparing definitions and records together.

Extend M1.5’s `ui/settings/SettingsScreen.kt` with `ui/settings/RestoreFlow.kt` and add `data/export/{SnapshotValidator,SnapshotRestorer}.kt`. Accept standalone JSON or the single `backup.json` member of the exported ZIP.

Read `backup.json` through SAF. Validate version, IDs, references, rating and timestamp fields, event type uniqueness and settings before presenting explicit full-replacement confirmation. Apply the exact validated payload. Delete dependents before types and insert types first. Replace records, event types and settings in one Room transaction. Only after commit rebuild reminder schedules. Cancellation, unsupported version, validation or transaction failure leaves existing data unchanged. Repeated restore creates no duplicates.

Add device test `SnapshotRestoreTest.kt` for replacement, repeated restore, bad version, duplicate IDs, missing references, invalid ratings/times/settings, cancellation, injected failure and schedule rebuild. Restore over extra local rows and compare the complete result with the original snapshot, including settings and metadata. Simulate a scheduler failure after commit and verify startup retries without changing restored data.

### 4.2 Release readiness

After M4.1, add `docs/release-checklist.md`, update `docs/{install,export-format}.md` and extend `DatabaseMigrationTest.kt` across every shipped schema. Record build, device and pass/fail evidence for each workflow below.

Run unit/connected suites. Verify airplane-mode flows, minimal permissions, backup/transfer exclusions and sensitive logging. Test signed install/update and one week of S24 use. Document install/update, aggregation, privacy, export and limitations. Choose a license only if distributing publicly.

## Acceptance proof map

| Spec outcome | Plan step and evidence |
|---|---|
| Under-10-second capture, nullable partial ratings, draft retention | M1.3 tests and M3.2 timed S24 use |
| Repeated independent events, LBRP, stable type history and exact undo | M1.4 tests, M2.1–2.3 fixture |
| Stable IDs, timestamp context, safe migrations | M1.2 and M1.6 tests |
| Daily/annual rules, both Year modes, leap/missing/future states | M1.3 daily aggregation and M2.1–2.2 Year tests |
| Inspect order, event-only days and edits refresh views | M2.3 tests and M2.4 origin and recreation checks |
| Rhythm counts, bucket edges and no synthetic readings | M3.1 tests |
| Today raw points, draft-safe navigation and dedicated capture isolation | M3.1.1 tests and S24 layout check |
| Local reminders, no missed observations, offline manual capture | M3.2 tests and S24 |
| Complete CSV/JSON snapshot and atomic replacement restore | M1.5 and M4.1 tests |
| Privacy, offline operation and signed updates | M1.1–1.2, M1.6, M4.2 checks |

## Release decisions

Use the proposed defaults above and in the [capture plan](plans/01-working-capture.md) for development. Confirm the permanent application ID (recommended `com.blkfinch.pulse`) and secure the signing key backup before the first personal install. Public distribution remains blocked pending a license choice. Neither decision blocks the debug shell.
