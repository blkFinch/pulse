# Pulse implementation plan

Build a private Android app that lets the user record mood, energy, libido, and events in seconds, then inspect the original observations behind a pattern. A three-rating check-in should take under ten seconds on the Galaxy S24. A user should be able to add LBRP without a new APK, record it more than once a day, find those days in Year, and take the raw data out in a documented export.

[Product spec](spec.md) defines behavior, data, and release gates. [Intent](intent.md) explains the product boundaries. Use [the design system](design/DESIGN.md), [component states](design/components.md), [tokens](design/tokens.json), and [review rubric](design/review-rubric.md) for the UI. Compare renders against the [offline prototype](design/prototypes/pulse.html). Follow the written requirements for notification entry, separate event management, calendar modes, and native persistence.

## Start here

The plan branch contains documentation and the browser prototype. There is no Android project, test suite, or CI yet. Paths and commands below are proposed. Start with PR 1 after this plan merges. Use one Android app module with Kotlin, Compose, Room, ViewModels, and Flow. Keep first-release work offline and free of accounts, analytics, network permissions, and health integrations. Observatory can consume the exported data later.

| Milestone | Build in this order | Exit evidence |
| --- | --- | --- |
| 1 · Working capture | PR 1 foundation → PR 2 capture and records → PR 3 export | Installable debug APK, signed in-place upgrade with synthetic data, and a readable snapshot |
| 2 · Pixel tracker | PR 4 Year and Inspect | Both calendars reproduce the same counts and averages and open the same underlying records |
| 3 · Rhythm and reminders | PR 5 Rhythm, then PR 6 alarms | Raw-sample bucket tests and hardware reminder checks |
| 4 · Personal release | PR 7 restore and release verification | Restore and migration tests, airplane mode checks, and a week of device use |

PR 1 owns the manifest, dependencies, theme, and first Room schema. PR 2 and PR 6 share capture navigation and the manifest. PR 3 and PR 7 share the snapshot codec and Settings. PR 4 and PR 5 share aggregation and chart presentation. Merge in order where those files overlap.

### Repository conventions and checks

Use `app/src/main/java/com/blkfinch/pulse/` for the proposed Kotlin files below. Paths under `test/` and `androidTest/` are relative to `app/src` and use the same package tree. Keep generated Room schemas in `app/schemas/`. Before the first personal install, confirm the permanent application ID. This plan proposes `com.blkfinch.pulse`.

After the wrapper exists, run these proposed commands from the repo root. Use `./gradlew` with the same tasks on Linux or macOS.

~~~powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
.\gradlew.bat :app:connectedDebugAndroidTest
~~~

The first command must pass for every implementation PR. The second requires a connected device or emulator. Use the S24 for capture timing, notification behavior, accessibility, and signed upgrade checks. Record the device, OS, viewport, font scale, and checks run in the PR. Use synthetic data for all verification.

## Contracts to establish first

- **Write and observe.** Compose emits actions to a screen ViewModel. The ViewModel validates the draft and calls `PulseRepository`. Room is the source of persisted state. DAO Flows feed the repository and screen state after commit. Mutations report success only after commit. Show a concise error and keep actionable input if a write fails.
- **Record identity.** Use UUIDv4 for new records and custom event types. Assign six fixed seed UUIDs once in source and pin them in a test. Allow rename and archive on seeded types. Preserve IDs on edit, rename, archive, and restore. Apply active-name uniqueness on create, rename, and reactivation using a trimmed, locale-independent lowercase key. Reject blank names. Use a nullable unique active key so archived types can retain their names.
- **Observation time.** Store the UTC instant and the recorded local date, time, IANA zone, and signed offset together. Use millisecond precision and ISO 8601 in exports. Read the clock once per record. Day views group by the stored local date. Timelines order by UTC instant with ID as a stable tie-breaker. Edit in the record's original zone, reject nonexistent spring-forward times with a correction hint, and require an explicit offset for ambiguous fall-back times. Show both offsets where repeated local labels would otherwise be indistinguishable.
- **Snapshot consistency.** Keep records, event types, and user settings in Room. Export one transactional read. Restore one transactional replacement, then refresh externally scheduled reminders after commit. Replacing tables and preferences in separate stores was considered. A crash between those writes could leave mixed data and settings. Keep the data transaction together and reconcile alarms on startup so a scheduling failure can recover independently.

## PR 1 · Installable shell and storage

**Prerequisite:** Approved plan. Verify installed SDK tools and choose compatible stable AGP, Kotlin, Compose, and Room versions. Target the latest stable Android SDK when implementing. Set minSdk to 34.

1. Add `settings.gradle.kts`, `build.gradle.kts`, `gradle/libs.versions.toml`, the wrapper, `app/build.gradle.kts`, and `.gitignore`. Ignore local SDK paths, build outputs, signing material, and personal exports. Commit the wrapper and schema files.
2. Add `app/src/main/AndroidManifest.xml`, `app/src/main/res/xml/backup_rules.xml`, and `data_extraction_rules.xml` in the same resource directory. Use app-private storage, disable cloud backup, and exclude sensitive records from device transfer. Inspect the merged manifest for permissions.
3. Add `MainActivity.kt`, `PulseApplication.kt`, `ui/PulseNav.kt`, and `ui/theme/PulseTheme.kt`. Use named token roles, square surfaces, system sans, neutral action controls, visible focus, and Android insets. Show Today first. Reveal Year and Rhythm as they ship.
4. Add `data/PulseDatabase.kt`, `data/PulseEntities.kt`, `data/PulseDao.kt`, `data/PulseRepository.kt`, `data/DefaultEventTypes.kt`, and `domain/ObservationTime.kt`. Create schema v1 with check-ins, event types, events, and typed settings. Index day queries and event type/date lookup. Seed Meal, Gym / workout, Ejaculation, Caffeine, Nap, and Meditation on database creation, including for fresh tests. Enforce valid references, at least one valid rating, and transactional writes. Commit exported Room schema and require explicit migration paths for later versions.

**Proof:** `androidTest/PulseDatabaseTest.kt` opens and reopens the DB, checks six stable default IDs, rejects a dangling event reference and duplicate active keys, and verifies a Mood-only check-in survives with null Energy and Libido. `test/ObservationTimeTest.kt` covers a travel edit, DST gap and overlap, and UTC/local round trips. Build and launch the debug APK in airplane mode.

## PR 2 · Capture, event types, and daily records

**Prerequisite:** PR 1. Add `ui/capture/{CaptureScreen,CaptureViewModel,CaptureForm}.kt`, `ui/today/TodayScreen.kt`, `ui/events/ManageEventTypesScreen.kt`, and `ui/records/DailyRecordsScreen.kt`. Wire these in `PulseNav.kt`.

1. Show Today with an immediately reachable inline Capture form, daily means, aligned sample chips, and expandable history. Show “No check-ins today” when empty and keep event-only history reachable. Use a second entry mode with the same form and an empty draft. Open it directly without averages when launched by a reminder.
2. In Mood, Energy, Libido order, show five glyph-free rating blocks, score and descriptor on selection, and tap-again clear. Dim and inset unselected blocks without shrinking their 48 × 48 dp hit areas. Give dim rating keys a visible edge where they blend into the surface. Disable Save for an empty draft and while its write is pending. After a committed inline Save, clear and refresh Today. After a committed dedicated Capture Save, finish that entry and return to its caller. This is the proposed resolution of the spec's return behavior for embedded Today.
3. Generate event keys from active definitions in saved order. Every tap writes an occurrence without saving or clearing ratings. Bind Undo to the specific occurrence ID shown. If a newer receipt replaces an older one, Undo applies to the visible receipt. A failed event or undo shows a retryable error and leaves the draft alone.
4. Put event type creation, rename, reorder, archive, and reactivation in Manage. Surface duplicate active names inline. When all types are archived, keep Add and Manage reachable. Add a chronological daily list with separate actions on each record. Apply the timestamp contract on edit. Recompute readouts from the affected old and new days. Ask before deleting from history.

**Proof:** `test/CaptureViewModelTest.kt` checks empty Save, select/clear, one write on repeated Save while pending, failed-save retry, and one Mood sample plus nulls after two Meal taps and one Undo. `androidTest/DailyRecordsTest.kt` verifies both entry modes, unique-name conflicts including reactivation, archive identity, long labels, event-only days, and edits that move a record between days.

## PR 3 · Snapshot export and signed upgrade

**Prerequisite:** PR 2. Add `data/export/{SnapshotV1,SnapshotCodec,SnapshotExporter}.kt`, `ui/settings/SettingsScreen.kt`, `docs/export-format.md`, and `docs/install.md`. Add a Settings action in the app header. Put Export in Settings in this milestone.

1. Read all records, definitions including archived types, and settings in one read transaction. Use Android's Create Document picker for a ZIP. Explain that other apps or sync services can read the exported file. Report success after the stream closes. On cancellation keep local data intact. On write failure explain that the destination may contain an incomplete file.
2. Define format version 1 before shipping the first export. The ZIP contains `manifest.json`, `checkins.csv`, `events.csv`, `event_types.csv`, and `backup.json`. Define manifest fields `format_version`, `exported_at_utc`, `full_snapshot`, and per-CSV `row_counts`. Use the same version in backup JSON with collections named `checkins`, `events`, and `event_types`, and a `settings` object. Snapshot record fields follow the spec's logical table names and field types. Include reminder settings even before the scheduler ships. Document JSON nulls, stable keys, the type ID join, complete column order, ISO times, signed minute offsets, and UTF-8 CSV quoting. Publish a synthetic example. Document that unsupported versions will be rejected on restore.
3. Confirm the application ID and dedicated signing key before capturing personal data. Keep the key and backup outside Git. Install a signed APK with synthetic records and install a second APK with the same ID and signer and a higher version code. Compare before and after. Track schema changes and add migration tests wherever applicable.

**Proof:** `test/SnapshotCodecTest.kt` checks headers, nulls, quoted labels with line breaks, complete fields, archived types, metadata, and time fields. `androidTest/SnapshotExporterTest.kt` checks coherent row counts, cancellation, and write errors. Independently join the exported CSVs and reproduce the known daily counts and means. Record restart and signed upgrade results in the PR.

## PR 4 · Year and Inspect

**Prerequisite:** PR 3. Add `domain/YearSummary.kt`, `ui/year/{YearScreen,YearViewModel}.kt`, and `ui/inspect/InspectScreen.kt`. Use the existing records actions and reactive repository.

1. Compute each daily mean from non-null samples of its metric. Round half up only for pixel category. Average the unrounded logged-day means equally for the annual figure and show one decimal. Compute event counts directly from occurrences by type and recorded local date. Include archived types, exact yearly totals, and distinct logged days. Shade five or more events as 5+.
2. Provide year navigation, Metrics and Events selectors, and Months and Compact layouts that preserve selection. Months uses aligned month rows and day columns with holes for invalid dates. Compact renders 365 or 366 chronological cells. Distinguish slashed gray missing cells, future recesses, and valid observations. Announce date, value, or state. Open any valid day via a pixel or full-size date navigation and Open day action.
3. In Inspect, show means and per-metric sample counts, discrete points at recorded times, and a separate event lane on the same time axis. Highlight the originating event type by shape and label, with its exact count and timestamps. Keep coincident records separately reachable and keep event-only dates useful. Back restores Year selection and scroll.

**Proof:** `test/YearSummaryTest.kt` checks leap day, rounding at 2.5, Mood 1 and 5 on day one and 5 on day two (3.0 daily, 4.0 yearly), and per-metric missing values. `androidTest/YearInspectTest.kt` logs LBRP twice on one day and once on an event-only day (two days, three occurrences), then checks the 5+ palette with six exact occurrences, archive history, drill-down, Back, and reactive edits/deletes in both layouts.

## PR 5 · Rhythm

**Prerequisite:** PR 4. Add `domain/RhythmSummary.kt` and `ui/rhythm/{RhythmScreen,RhythmPlot}.kt`.

1. Offer 7, 30, and 90 local calendar days ending today (default 30). Group each metric's non-null raw samples into 1, 2, or 4-hour buckets from local midnight (default 2). Use the stored local date and time. Explain the effect of logging frequency on the result.
2. Keep the axes fixed at 1–5 and 00–24. Start with all series visible, using circle, square, and diamond. Keep at least one visible. Mark every measured bucket mean. Use the design's shape-preserving curve as a visual guide within populated runs and break at gaps. Use straight segments for runs of two and points for isolated means. Never use the curve to compute readouts.
3. Snap touch and previous/next actions to buckets. Distinguish hidden series, zero samples, and an entirely empty range. Give TalkBack the same interval, mean, and count as the visible readout.

**Proof:** `test/RhythmSummaryTest.kt` covers 01:59 vs 02:00, today in all ranges, independent nulls, and 3.7 from three samples of 1, 5, and 5 in one bin. `androidTest/RhythmScreenTest.kt` checks fixed axes and the stepper, gap, hidden, and empty states.

## PR 6 · Local reminders

**Prerequisite:** PRs 2 and 5. Add `notifications/{ReminderRules,ReminderScheduler,ReminderReceiver,ScheduleResetReceiver}.kt` and `ui/settings/ReminderSettings.kt`. Update the manifest and connect direct Capture entry.

1. Use inexact AlarmManager and a generic local notification channel. Default to 09:00, 12:00, 15:00, 18:00, and 21:00 local time. Let the user configure times, days, quiet hours, and off. Proposed defaults are no separate quiet-hours window and no catch-up notifications. Skip nonexistent local slots, use the earlier offset for repeated slots, and drop reminders delivered over 60 minutes late or in quiet hours.
2. Schedule the next eligible slot, rebuild on boot, clock and zone changes, settings changes, and app startup. Recheck current settings and permission before posting. Store no observation for a denied, missed, or dismissed prompt.
3. Tap “Time for a check-in” to open the dedicated empty Capture entry. Use generic lock-screen content. Save returns to the prior activity, including when the app was already open. Manual capture remains available when notifications are turned off or denied.

**Proof:** `test/ReminderRulesTest.kt` covers defaults, off, day changes, overnight quiet hours, lateness, and DST. `androidTest/ReminderEntryTest.kt` checks disabled permission and the notification route. On the S24, verify reboot and time changes, lock-screen privacy, and a three-rating Save returning to the caller in under ten seconds in ordinary use.

## PR 7 · Restore and personal release

**Prerequisite:** PRs 3 and 6. Add `data/export/{SnapshotValidator,SnapshotRestorer}.kt`, `ui/settings/RestoreFlow.kt`, and `docs/release-checklist.md`. Update install and export documentation.

1. Use the file picker to open a supported backup or its containing ZIP. Validate the version, shape, IDs, references, active names, timestamps, values, and settings before mutation. Read the expected member directly without unpacking paths. Show what the restore replaces and get explicit confirmation. Cancellation leaves the DB untouched.
2. In one transaction replace the old rows, types, and settings with the validated snapshot. Delete dependents before definitions and insert definitions before dependents. Preserve IDs and data exactly. Repeated restore lands on the same state. A write failure rolls back everything. Refresh or reconcile reminders from restored settings after commit.
3. Run migration and signed update checks with existing synthetic data. Review permissions, backup exclusions, export warnings, and sensitive logging. Exercise all essential workflows in airplane mode. Complete at least one week on an S24 before calling the personal release ready. Record limitations and choose a license before public distribution.

**Proof:** `test/SnapshotValidatorTest.kt` rejects unsupported versions, invalid ratings, duplicate IDs, and dangling event types. `androidTest/SnapshotRestoreTest.kt` checks full replacement, ID/settings round trips, repeated import, cancellation, and rollback after an injected write failure. `androidTest/PulseMigrationTest.kt` covers every shipped schema transition once a migration exists. Attach release checklist results.

## Acceptance evidence by workflow

| Product requirement | Evidence to attach |
| --- | --- |
| Fast, partial, independent capture and editable event history | PR 2 capture and daily-record tests. PR 6 S24 timing and return check. |
| LBRP on event-only days, archival history, and exact counts | PR 4 Year/Inspect tests in both layouts, including six occurrences. |
| Correct rounding, separate metric gaps, local days, and raw-sample time buckets | PR 1 time tests, PR 4 Year summary and drill-down tests, and PR 5 Rhythm tests. |
| Data ownership, repeatable restore, and durable updates | PR 3 independent CSV read and signed upgrade. PR 7 migrated records and validated restore, including cancellation and failure. |
| Private offline use and optional reminders | PR 1 merged manifest review, PR 6 permission and reminder tests, and PR 7 offline device checklist. |

## Review before implementation

Confirm the package ID before personal signing. Review the inline Save behavior, original-zone timestamp editing, and reminder defaults above as implementation choices. The reminder and editing policies can be adjusted before the corresponding feature ships. Keep the first release focused on the workflows in the spec.

Review the UI against the linked rubric at normal and large font sizes with TalkBack. Pay particular attention to reachable Save and Undo, low-rating contrast, dates and bucket values that can be opened without precise gestures, visible focus, and restoring view state after Back.

This planning change adds no implementation. The test files, Gradle tasks, and device checks above describe the evidence required from future PRs.
