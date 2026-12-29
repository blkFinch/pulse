# Milestone 1 — Working capture

Follow the [roadmap, path conventions and verification commands](../plan.md#delivery-order) and [shared contracts](../plan.md#contracts-to-establish-first). Each section is one PR and depends on the preceding section. Run the shared checks plus the proof below. Use synthetic data only.

## 1.1 Native project

**Prerequisite** — Verify installed SDK tools and choose compatible stable AGP, Kotlin, Compose, and Room versions. Target the latest stable Android SDK when implementing. Set minSdk to 34.

1. Add `settings.gradle.kts`, `build.gradle.kts`, `gradle/libs.versions.toml`, `gradle.properties`, `gradlew`, `gradlew.bat`, `gradle/wrapper/{gradle-wrapper.jar,gradle-wrapper.properties}`, `app/build.gradle.kts`, and `.gitignore`. Ignore local SDK paths, build outputs, signing material, and personal exports. Commit the wrapper.
2. Add `app/src/main/AndroidManifest.xml`, `app/src/main/res/xml/backup_rules.xml`, and `data_extraction_rules.xml` in the same resource directory. Use app-private storage, disable cloud backup, and exclude sensitive records from device transfer. Inspect the merged manifest for permissions.
3. Add `MainActivity.kt`, `PulseApplication.kt`, `ui/PulseNav.kt`, and `ui/theme/PulseTheme.kt`. Use named token roles, square surfaces, system sans, neutral action controls, visible focus, and Android insets. Show Today first. Reveal Year and Rhythm as they ship.

**Proof** — Build from a clean checkout, inspect the merged manifest for absence of INTERNET and launch Today on the S24 in airplane mode.

## 1.2 Database and repository

Add `data/PulseDatabase.kt`, `data/PulseEntities.kt`, `data/PulseDao.kt`, `data/PulseRepository.kt`, `data/DefaultEventTypes.kt`, and `domain/ObservationTime.kt`. Create schema v1 with check-ins, event types, events, and typed settings. Index day queries and event type/date lookup. Commit the exported Room schema and require explicit migration paths for later versions.

Implement the three tables and constraints in [spec.md](../spec.md#data-model-and-aggregation-semantics). Check rating range and require at least one non-null rating per check-in. Add the event type foreign key with delete restriction and index by type and local date. Seed fixed IDs for Meal, Gym / workout, Ejaculation, Caffeine, Nap, and Meditation exactly once. Store reminder settings locally. Configure schema export in `app/build.gradle.kts` and verify the M1.1 backup exclusions.

Inject a clock/time-zone source so tests can use fixed values. Create observation timestamps and recorded local fields from one instant and zone. On a timestamp edit, update all time fields together and retain the recorded zone unless the user explicitly changes it.

**Proof** — Device test `PulseDatabaseTest.kt` opens and reopens the DB, checks six stable default IDs, rejects a dangling event reference and duplicate active keys, and verifies a Mood-only check-in survives with null Energy and Libido. `ObservationTimeTest.kt` covers a travel edit, DST gap and overlap, and UTC/local round trips. Also reject an all-null row and scores 0 and 6. Test both offsets for the same repeated hour. Never use destructive migration fallback.

## 1.3 Today and Capture

Add `ui/capture/{CaptureScreen,CaptureViewModel,CaptureForm}.kt`, `ui/today/{TodayScreen,TodayViewModel}.kt` and `CaptureActivity.kt`. Register the dedicated activity in the manifest and wire Today in `ui/PulseNav.kt`. Exercise dedicated entry with a test intent until M3.2 supplies the notification.

Map tokens to named Compose theme roles. Use square flat surfaces, system sans with tabular figures, 16 dp content gutter and neutral actions. Place Pulse/date above Today, Year and Rhythm navigation.

Add `domain/DailyAggregation.kt` and use it in Today’s ViewModel. For each recorded local date, return each metric’s non-null sample count and unrounded mean. When the count is zero, return a null mean. Use this same calculation in Year and Inspect.

In `DailyAggregationTest.kt`, supply two check-ins on one date with Mood 1 and 5 and Libido skipped both times. Expect Mood 3.0 with two samples and Libido with zero samples and no mean. An empty day gives zero samples and no mean for every metric.

Today shows each metric’s daily mean to one decimal, one small square per check-in oldest first with a missing slot per skipped metric, check-in count/latest time, and expandable raw history. Exclude events from the squares. With no check-ins, show “No check-ins today” and omit the time. Keep event history visible on event-only days.

Share one capture form between Today and notification entry. Start every metric unselected. Use five glyph-free ordered color blocks with a full-height selection and inset alternatives, show selected score and descriptor, allow tapping the selected value to clear it, and expose score/descriptor/selected/clear semantics to TalkBack. Keep interactive targets at least 48 dp. Disable Save when empty or while saving. Persist only selected values. On failure retain the draft and allow retry. Manual save clears/refreshes Today. Notification save returns to its previous activity.

Add `CaptureViewModelTest.kt` for empty, partial, full, in-flight and failed writes. Verify repeated Save while pending writes once. Add device test `CaptureScreenTest.kt` for select/clear, disabled Save, accessibility semantics, manual completion and dedicated entry.

**Proof** — Launch from a test caller and save Mood 4, Energy 2, Libido 3. Verify one row and return to the caller. Repeat inline and verify Today refreshes. Time a real notification in M3.2.

## 1.3.1 Today and Capture visual refinement

After [1.3](https://github.com/blkFinch/pulse/pull/7), land one UI PR before 1.4 touches the same screens. Use the [approved Today mockup](references/today-1.3.1.png) for layout. Its values and clock are synthetic. Keep [product behavior](../spec.md), the existing rating colors and the [selection states](../design/components.md). This step supersedes 1.3’s sans type, inset rows, charcoal grouping and matching tab fill on these screens. Leave Room, aggregation, ViewModels, navigation destinations, event controls and the HTML prototype alone.

### Implementation order

1. **Theme.** Update [DESIGN.md](../design/DESIGN.md), [components.md](../design/components.md), [tokens.json](../design/tokens.json) and [review-rubric.md](../design/review-rubric.md) alongside `ui/theme/PulseTheme.kt`. Give Today and Capture one flat black canvas with warm white text, a 2 dp rule and zero rating gap. Keep the small history squares spaced. Use offline Compose `FontFamily.Monospace` with the existing compact type sizes and weights. Keep the brand and averages prominent, metric labels mixed case, and section, tab and save labels uppercase. Use tokens for colors and sizes rather than sampling the image.
2. **Folder tab.** In `ui/PulseNav.kt` render PULSE and the live local date with 16 dp text gutters. Preserve wrapping. Keep TODAY selected in the first third, solid warm white with dark text. Draw the rule across the remaining width, touching the tab’s bottom-right corner at its exact baseline. Align to the measured row bottom so font scaling cannot detach it. Keep future tab slots empty.
3. **Summary.** In `ui/today/TodayScreen.kt` remove the contrasting panel fill. Keep three equal columns, one decimal, skipped slots, and the expandable count/latest-time row. Draw the second and only other rule across the full width immediately below that row, outside its padded container. Expanded history appears below the rule before capture. Keep the boundary on empty and event-only days. No side borders, column rules or extra lines between metrics.
4. **Capture.** In `ui/capture/CaptureForm.kt` move horizontal padding from the form to labels, descriptors, errors and save contents. Give each row five equal, touching, glyph-free blocks spanning the safe content width. Keep the 53 dp height, existing palette order and at least 48 dp touch targets. Keep the selected block full height, dim siblings with the existing 5 dp vertical paint inset, and leave hit areas unchanged. Make Save full width with time aligned right and the existing disabled treatment. Preserve scrolling, focus, TalkBack, retry and feedback.

**Main risk.** Both Today and `ui/capture/CaptureScreen.kt` use `CaptureForm`. Padding the entire screen would also inset the strips. Apply insets once at the screen boundary and gutters only to text. Keep dedicated capture free of Today chrome. Preserve toggle, clear and save callbacks. Manual save refreshes Today, dedicated save returns to the caller, and failed writes retain the draft.

### Acceptance and evidence

- **Layout.** Extend `TodayLaunchTest.kt` to check the selected tab on empty launch. Extend `ui/capture/CaptureScreenTest.kt` to compare each row’s first and last block bounds with the safe content edges and adjacent bounds with one another, allowing one pixel for rounding. Repeat after selecting Mood 4. Expect unchanged hit bounds and the “4 · Good” descriptor. Verify Save spans the same width.
- **Behavior.** Run existing select/clear, partial save, time rollover, event-only and `ui/capture/CaptureActivityEntryTest.kt` cases. Verify empty Save stays disabled, a Mood-only save leaves Energy and Libido missing, and dedicated entry saves once and returns. Keep the failed-write and retry checks in `ui/capture/CaptureViewModelTest.kt`.
- **Visual proof.** On S24, capture Today with synthetic (Mood, Energy, Libido) rows (4, 3, 3), (4, 2, skipped), (3, skipped, skipped). Expect 3.7, 2.5 and 3.0 with matching missing slots. Compare both rules, uninterrupted strips and typography to the reference. Attach collapsed and expanded views plus dedicated capture with a partial selection. Check large text, narrow width and TalkBack for clipping, missing controls or lost state. Record OS, viewport and font scale.
- **CI.** Follow [verification](../plan.md#verification) on the implementation PR. Run `./gradlew --no-daemon --stacktrace :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleDebugAndroidTest` and `./gradlew :app:connectedDebugAndroidTest` on API 34. Link the passing run and confirm the named device tests executed before review.

## 1.4 Events

Add `ui/events/ManageEventTypesScreen.kt` and `ui/records/DailyRecordsScreen.kt`. Extend `ui/PulseNav.kt`, `ui/capture/CaptureForm.kt`, `ui/capture/CaptureViewModel.kt` and `data/{PulseDao,PulseRepository}.kt` for event actions and history.

Add a separate event-type management screen for create, rename, reorder, archive and reactivate. Reject blank and duplicate active names on create/rename/reactivate. Render active event keys in user order. Adapt columns for long names or large text.

Each tap immediately writes one occurrence, even when Save is disabled, and leaves ratings untouched. Show feedback after commit. Failed writes or undo preserve the draft and allow retry. Undo identifies the exact occurrence UUID. Provide a daily list with edit and confirmed delete for both check-ins and events. Refresh both dates when an edit crosses midnight. Keep archived type identity and history.

Add `EventRepositoryTest.kt` and device test `CaptureEventTest.kt` for repeated events, event-only days, ordering, duplicate names, archive/reactivate, exact undo, FK delete restriction, draft preservation and null ratings.

**Proof** — Rename and archive each default, reactivate it and verify the ID survives. With all types archived, Manage remains reachable. Log an event with Save disabled on a separate day. Select Mood 4, log Meal twice, undo one and save. Expect one Meal, Mood 4, Energy null and Libido null.

## 1.5 Full snapshot export

Add `data/export/{SnapshotV1,SnapshotCodec,SnapshotExporter}.kt`, `ui/settings/SettingsScreen.kt`, `docs/export-format.md` and `docs/examples/pulse-v1/` (synthetic files only). Wire a header action to Settings in `ui/PulseNav.kt` and expose Export there.

1. Read all records, definitions including archived types, and settings in one read transaction. Use Android's Create Document picker for a ZIP. Explain that other apps or sync services can read the exported file. Report success after the stream closes. On cancellation keep local data intact. On write failure explain that the destination may contain an incomplete file.
2. Define format version 1 before shipping the first export. The ZIP contains `manifest.json`, `checkins.csv`, `events.csv`, `event_types.csv`, and `backup.json`. Define manifest fields `format_version`, `exported_at_utc`, `full_snapshot`, and per-CSV `row_counts`. Use the same version in backup JSON with collections named `checkins`, `events`, and `event_types`, and a `settings` object. Snapshot record fields follow the spec's logical table names and field types. Include reminder settings even before the scheduler ships. Document JSON nulls, stable keys, the type ID join, complete column order, ISO times, signed minute offsets, and UTF-8 CSV quoting. Publish a synthetic example. Document that unsupported versions will be rejected on restore.

Use ISO 8601 UTC instants ending in Z, signed minutes for offsets, CSV headers in spec order, empty null fields, and verbatim metadata. Document scales and JSON settings as `{ "enabled": true, "times": ["09:00","12:00","15:00","18:00","21:00"], "days": [1,2,3,4,5,6,7], "quiet_hours": null }`. Days use ISO weekday numbers. A configured quiet window has `start` and `end` in local HH:mm.

Add `CsvExportTest.kt` with an independent CSV parser and `SnapshotExportTest.kt` for file entries, manifest counts and field preservation. Join every occurrence to its type by ID. Verify the parsed files reproduce event counts and metric means.

**Proof** — Device test `SnapshotExporterTest.kt` uses a test document provider. Check all five entries, cancellation, failed close and a concurrent insert. A concurrent row appears everywhere applicable or nowhere. Include Unicode, quotes, commas, embedded newlines and archived types in the independent CSV read.

## 1.6 Personal update safety

Update `app/build.gradle.kts` and document signing and updates in `docs/install.md`. Add a release build with the chosen permanent application ID. Sign with a dedicated release key stored outside Git and back it up securely. Increment version code for updates.

**Proof** — Install a signed v1 build with synthetic data and verify persistence after restart. Add a v1 → v2 index on check-in local date and UTC time in `data/PulseEntities.kt` with an explicit migration in `data/PulseDatabase.kt`. Commit both schemas in `app/schemas/` and verify them in device test `DatabaseMigrationTest.kt`. Install an in-place signed update and verify IDs, timestamps, ratings, event references and settings survive. Do not use personal records before the application ID and key backup are settled.

**Exit gate** — All checks pass. Both capture routes return correctly, repeated LBRP taps preserve the draft, the documented export matches the fixture and the signed update preserves all records.
