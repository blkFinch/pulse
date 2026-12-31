# 1.7 · Configurable metrics

Schedule after the completed 1.1–1.6 and 2.1 work. Merge the four PRs below in order before 2.2. A person can repurpose the third slot as Pain with scores 1–5 meaning None, Mild, Moderate, Severe and Extreme. A previously recorded 4 then reads as Severe. This applies across the entire history, including the next export.

## 1.7.1 · Definitions and migration

**Dependency:** 2.1. In domain/DailyAggregation.kt, Metric currently owns display strings as well as identity. Keep its three enum cases and their stable mapping to mood, energy and libido. Give each an explicit wire key. Move the current labels and ordered descriptors into one immutable default catalog. During the transition, delegate existing presentation accessors to that catalog. Keep DailyAggregation and YearSummary computations intact.

Store the current definitions in Room. PulseDatabase v2 already stores settings beside check-ins and PulseRepository reads a transactional export. Separate preferences would need cross-store coordination for export and restore. A settings JSON blob could participate in the transaction but would move slot validation and uniqueness entirely into application code. Prefer a metric_definitions table keyed by the existing three wire keys, with display name, unique normalized name key and five required text columns in score order. Use the same seed routine for fresh installs and additive 2→3 migration. Export schema 3, retain 1→2 and existing triggers. Restrict keys to the three slots and expose only updates after seeding. Reset copies one catalog entry. Never reseed on open.

Expose an ordered Flow of complete definitions and a transactional single-slot update. In the write transaction validate all fields and uniqueness, detect stale editor values, and check for any non-null observation in that slot before committing an unconfirmed change. Return a confirmation-required result without writing. Bind confirmation to the reviewed slot and old/new definition. A competing edit requires reloading. A no-op succeeds without warning.

**Acceptance and tests.** Pin all 18 default strings and ID/column mappings. JVM-test validation, normalization and score indexing including boundaries. Device-test fresh creation, 1→2→3 and 2→3 upgrades, uniqueness under competing edits, observation arriving before save, stale confirmation, cancel, reset and reopen. Compare complete synthetic rows before and after, including IDs, nullable ratings, UTC and local fields, zone, offset, audit timestamps, event references and settings. Exercise original rating/foreign-key constraints post-migration. Keep existing daily and annual suites green and compare summaries before and after a rename.

## 1.7.2 · Self-describing snapshots

**Dependency:** 1.7.1. Extend the repository snapshot transaction to read definitions alongside records. Advance the public format independently to v2 in manifest and backup. Keep existing CSV headers, cell meanings and null encoding. Add metric_definitions.csv with header metric_id,name,score_1,score_2,score_3,score_4,score_5 and manifest count 3. The metric_id equals the checkins.csv column name. Include all three rows in slot order, even on empty installs. In backup.json include metric_definitions as objects with metric_id, name and descriptors (five strings ordered by score). Document both versions and ship a synthetic Pain example while retaining the v1 fixture.

Define and unit-test a version-dispatched definition reader for future 4.1 restore. A v1 payload supplies the frozen v1 default catalog regardless of destination customizations. V2 requires exactly one valid definition per known key. Reject unknown versions, missing/extra slots, invalid labels, duplicate names/IDs and wrong descriptor counts before replacement. In 4.1 restore the validated definitions, settings and records together after full-replacement confirmation. Restore uses backup.json as authority. Defer the restore UI and database replacement to 4.1.

**Acceptance and tests.** Parse generated CSV and JSON independently. Join a historical libido=4 to Pain/Severe using only archive contents, with a skipped value on another row. Check CSV quoting with Unicode, commas and quotes, names, descriptor order, manifest counts and agreement between representations. Exercise both version fixtures and malformed v2 variants. Extend SnapshotExporterTest with a concurrent definition edit between table reads and verify a coherent snapshot. Retain stream-failure and cancellation coverage.

## 1.7.3 · Existing screens consume definitions

**Dependency:** 1.7.2. Feed repository definitions through the existing UI state to TodayScreen, CaptureForm (inline and CaptureActivity), expanded history, DailyRecordsScreen and its edit controls. Replace literal labels and enum presentation accessors, including clear actions and selected-state semantics. Keep drafts, palette lookup, column order and editing keyed by Metric. Show the current definition for every historical value. Wait for the first Room emission before displaying labels. Subsequent updates preserve unsaved selections.

**Acceptance and tests.** Seed Pain in Room and exercise both capture entry points, an open draft, Today averages/history, daily records and edit/save. Compose tests assert visible labels and TalkBack semantics for selected, skipped and cleared values. Verify a 4 still writes to libido, unrelated nulls survive and dedicated Save returns to its caller. Exercise long labels at enlarged font scale on a narrow viewport. Follow the 1.3.1 reference for the three aligned columns, uninterrupted rating strips and full-width save action. Wrap labels and allow vertical scrolling. Preserve all five hit targets.

## 1.7.4 · Settings editor and upgrade proof

**Dependency:** 1.7.3. Add Metrics to Settings in PulseNav. List three slots in fixed order. Edit one name and five numbered descriptors together, with explicit Save, Cancel and Reset to defaults. Show field-specific errors and retain input on validation failure. Reset uses the same validation and confirmation path as Save. When history exists, show the old and proposed labels and explain that past records for this slot will use the new name and descriptors while recorded scores stay the same. Offer Cancel and Apply. A skipped slot on every check-in has no history for this purpose.

**Acceptance and tests.** Drive the Pain example from Settings through restart, export and reset. Cover descriptor-only edits, no-op, blank/duplicate input, conflicts on reset, all-null-for-slot history, warning cancellation and confirmation. Verify the other slots and historical rows after every action. Compose-test focus, labeled fields, validation errors and accessible dialog actions. On device check TalkBack order, maximum supported text size, keyboard reachability and ordinary sub-ten-second capture. Use synthetic records for an in-place same-key APK update from the pre-migration version, customize, then update again with a higher version code and verify customization and observations survive.

## Product decisions for review

- Recommend 16 Unicode code points for a name and 32 for a descriptor after trimming and NFC normalization. Keep labels single-line input, reject blank/control characters, compare names with locale-independent lowercase keys, and allow repeated nonblank descriptors. Test the limits and one beyond with supplementary characters. Validate layout with maximum-width strings and wrapped display text.
- Allow a slot to use another slot’s unused default name. If that blocks a later reset, identify the conflicting slot and let the user rename it first. Never silently rename a second slot.
- Use the current definition for the whole slot. There is no definition timeline. Slot count, order, color ramps, five score positions and all aggregation math stay fixed.

## Review gates

Use synthetic fixtures. For each implementation PR run the repository Gradle assemble, unit, lint and instrumentation-APK checks in AGENTS.md. Execute connectedDebugAndroidTest on an available device/emulator or record the deferral and verify the instrumentation CI job. Record latest-head CI and distinguish compilation, executed tests and physical-device evidence. Year, Inspect, Rhythm and restore implementation remain in their scheduled milestones.
