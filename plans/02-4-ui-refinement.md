# 2.4 — UI Refinement and Navigation Consolidation

Land after 2.1–2.3 and [PR #28](https://github.com/blkFinch/pulse/pull/28) (`c10ea8f`), before 3.1. Make capture the primary action on Today, use one detailed day view and give Year more room for pixels. Follow the [spec](../spec.md#year-view), [components](../design/components.md) and [1.3.1 hierarchy](01-working-capture.md#131-today-and-capture-visual-refinement).

## Decisions for review

| Question | Recommended default and reason |
| --- | --- |
| Combine history and navigation? | Keep a quiet **Daily records** action beside the history toggle. The toggle previews raw entries in place and is inactive without history. Sharing it would make empty days hard to open and change an established gesture. |
| Where can users add types? | Settings → Event types, even with zero active types. Give the empty capture state a short direction to Settings. Keep dedicated capture focused on logging and returning to the caller. |
| What survives navigation? | Fresh Year starts Compact. Retain the chosen layout for the current session, including recreation. Inspect day stepping stays local to that visit. Back restores the original selection. No new persisted preference or disk storage of drafts. |
| How much should fit? | Aim for the complete grid on first view at default S24 scale with ordinary metric labels. Allow controls below it to scroll. Keep readability and full-size alternatives when space runs out. Measure Events separately because its selector wraps. |
| Pin month headings? | Start with static headers. Year shares the outer scrolling column with the app header. A second vertical scroller risks competing gestures and lost position. If the last rows are ambiguous on device, try repeating the header below row 31. Only pin within the grid if one scroll owner, unobscured focus and Back restoration can be demonstrated. |

Keep the industrial black canvas, warm-white monospace labels, neutral square actions, full-width surfaces, gutters on text and existing data colors. PR #28 supersedes the original single-tab drawing instructions. Preserve bottom-aligned tabs and the continuous 2 dp rule below **both** tabs in `ui/PulseNav.kt`. Keep the summary divider, aligned history squares, touching five-key strips and full-width Save.

## Delivery order and paths

Use four draft implementation PRs in order. Paths below start at `app/src/main/java/com/blkfinch/pulse/`. **Device**, **JVM** and **Debug** paths substitute `androidTest`, `test` and `debug` for `main` respectively. Each PR includes its tests and passes the verification gate below.

1. **2.4.1** depends on #28. Move event management.
2. **2.4.2** depends on 2.4.1. Consolidate day navigation. Both touch `ui/PulseNav.kt` and Device `ui/capture/CaptureEventTest.kt`. Land Settings routing first.
3. **2.4.3** depends on 2.4.2's origin and recreation coverage. Change the Year default and layout action. Keep Months geometry unchanged in this PR.
4. **2.4.4** depends on 2.4.3. Transpose Months. Both Year PRs touch `ui/year/YearScreen.kt` and Device `ui/year/YearScreenTest.kt` and `ui/year/YearInspectTest.kt`. Migrate shared test helpers once in 2.4.3. Keep the navigation shell and scroll ownership stable during grid work.

### 2.4.1 — Settings owns event types

- Add an always-present Event types action next to Metrics in `ui/settings/SettingsScreen.kt`. In `ui/PulseNav.kt` wire it to the existing `ui/events/ManageEventTypesScreen.kt`. Route visible and system Back from management to Settings, then the original tab. The outer BackHandler currently falls through to the main screen. Respect management's busy guard and existing export and Metrics flows.
- Remove Manage, inline Add event type and the management callback from `ui/capture/CaptureEvents.kt` and both callers. Remove the dedicated management branch and unused state in `CaptureActivity.kt`. Distinguish loading from all archived. Keep quick keys in user order with #28's adaptive 3/2/1 columns, wrapping centered labels, equal widths and empty trailing slots.
- Retain the reserved feedback area above the keys, polite name/time announcement, accessibility-adjusted five-second timeout keyed by occurrence ID, Undo, Retry and Dismiss. Keep `ui/capture/CaptureViewModel.kt` commit, in-flight and ID guards intact. Hiding feedback must never remove an event.

**Acceptance and tests.** Rewrite Device `ui/capture/CaptureEventTest.kt`'s `manageRemainsAvailableWithEveryDefaultArchived` to go through Settings, create and log a type, then reactivate an archived default. Exercise both Back paths with an unsaved rating. Verify duplicate rejection, rename, order, archive, stable IDs and history. Retain repeated tap, exact Undo, single retry and dedicated Save/return cases. Check no management action in either form. Run JVM `ui/capture/CaptureViewModelTest.kt` including stale timeout after a newer tap. Run Device `ui/capture/CaptureActivityEntryTest.kt` and `ui/settings/MetricsSettingsScreenTest.kt`. Confirm an event saves with ratings empty and two taps plus one Undo leave one event and the draft intact.

### 2.4.2 — Today and Year open Inspect

1. Move Daily records out of the event slot in `ui/PulseNav.kt`. Pass an explicit callback to `ui/today/TodayScreen.kt`. Use separate sibling targets above the divider. Constrain the currently full-width HistoryToggleRow, stacking when necessary. Preserve count, latest time, expansion semantics and event-only history. Keep navigation enabled on empty days and out of dedicated capture.
2. Use one Inspect opener and one close callback for the screen button and system Back in `ui/PulseNav.kt`. Keep the saveable selected tab as origin while Inspect overlays it. Remove both forced Year assignments. Today passes the current local date from the existing clock-backed Today state and null type. Test midnight and zone changes. Year passes the tapped or stepped date and only the Events type ID. Clear stale arguments on close. Retain a fresh navigation ID per open so reopening the same date after stepping starts on the requested day.
3. Keep Today, Capture and Year ViewModels and both scroll states above destination branches. Preserve expansion, nullable draft, selected year, mode, slot, type and date. Keep the keyed `ui/inspect/InspectViewModel.kt` responsible for the visited day during recreation. Verify `ui/inspect/InspectScreen.kt` invokes the existing mutation callback only for successful event changes. An unrelated edit must leave the current Undo available.
4. **Parity gate before removal.** Compare `ui/records/DailyRecordsScreen.kt` with Inspect using identical fixtures. Verify empty and event-only days, previous/next across year boundaries, oldest-first coincident entries, current descriptors, nullable rating edits, timestamp correction for both kinds, cancellation, errors and confirmed deletes. Check unchanged recorded date, zone, offset and instant on rating-only edits, DST gap rejection and explicit overlap choice. Moving a record across midnight refreshes both dates. Once covered, delete that file, destination, imports and orphaned helpers. Search `app/src` for `DailyRecordsScreen`, `TodayDestination.DailyRecords` and obsolete `records-` tags. Keep shared repository operations.

**Regression migration**

- Device `ui/capture/CaptureEventTest.kt` — migrate correction/delete and both feedback reconciliation cases to `inspect-event-<id>-edit`, `inspect-edit-date`, `inspect-edit-time`, `inspect-save-edit`, ID-specific delete and `inspect-confirm-delete`. Assert stored rows, matching feedback removal, nonmatching feedback survival, matching failed Undo retry clearance and draft retention after Back.
- Device `ui/MetricDefinitionsUiTest.kt` — migrate the seeded Pain history/edit case to Inspect's check-in ID and `inspect-libido-5` tags. Keep the selected-state assertion and verify stored Mood 2, Energy null and libido 5. Run JVM `ui/inspect/InspectViewModelTest.kt` for both affected dates.
- Extend Device `ui/year/InspectRecreationTest.kt` using Debug `ui/year/YearInspectActivity.kt`. Keep the March 12 → 13 assertion. Add Today with expanded history, nonzero scroll and a partial draft, plus Year with a nondefault selection and archived event. Record a visible anchor and offset, step in Inspect, recreate with ActivityScenario, verify the visited day, then return by each Back path in separate runs. Assert source controls and scroll before any test scroll. Save the retained draft once and verify nulls. Reopen from the other tab and check no stale highlight. Repeat with rotation and while on the source screen. Check a post-recreation edit reaches live Room flows. The debug activity closes its database on destroy, so ensure retained models keep a valid test database across recreation if needed. This tests activity recreation, without promising process-death recovery of sensitive drafts.

### 2.4.3 — Compact first and one layout action

- Change both `YearUiState.layout` and the ViewModel layout flow in `ui/year/YearViewModel.kt` to COMPACT. In `ui/year/YearScreen.kt` replace the two layout chips with a secondary monospace text button near year navigation, wrapping independently. Use one stable `year-layout-toggle` tag, visible focus, current-layout state description and destination label “Show months” or “Compact view”. Only invoke selectLayout.
- Render YearLegendAndTotals exclusively in Months, including its title. Keep year navigation, mode and individual selectors in both layouts. Preserve DateNavigationRow and Open day, exact spoken values, archived selections and cell taps. Keep chronological square cells and inert last-row padding.
- **Fit estimate.** Measure usable width W after gutters and insets. With gap g and n columns, side = (W − (n − 1)g) / n. Height = ceil(days / n) × (side + g) − g. For illustrative W = 328 dp and g = 3 dp, 366 days take about 635 dp at 14 columns or 473 dp at 16. Compare with actual safe height remaining below selectors on S24. Start at 14, evaluate 16 if needed, and trim excess vertical spacing first. Measure outside the unbounded vertical scroll content. Reject denser variants if slashes, focus or colors become unclear. Document the chosen count and overflow.

**Acceptance and tests**

- JVM `ui/year/YearViewModelTest.kt` — assert the initial and loaded defaults. Exercise Compact → Months → Compact with a previous year, nondefault metric, event ID and date. Explicitly change layout before asserting a transition. Keep JVM `domain/YearSummaryTest.kt` unchanged.
- Device `ui/year/YearScreenTest.kt` — replace old layout chip clicks and selected assertions with toggle label, state and grid assertions. Check Compact first, absent title/key/totals in both modes, 365/366 cells, endpoints, leap day, cell tap and full-size Open day. Enter Months explicitly for navigation totals, Mood → missing Libido, renamed definitions, legends and event counts. Check switching back preserves selections. Update any initial Months waits in the launch helpers.
- Device `ui/year/YearInspectTest.kt` — update `openLbrpYear` to wait for the selector or grid instead of a hidden legend. Assert both layouts mark the same dates and announce one and two occurrences. Check two days/three occurrences in Months. For six on one day assert 5+ category and exact six in semantics, with one day/six total in Months. Retain rename/archive/reactivate, edit/delete refresh, event-only timestamps, highlighted type and Back scroll checks. Repeat recreation from both layouts.

### 2.4.4 — Twelve months across

Replace MonthsGrid's horizontally scrolling 31-column body and fixed headers in `ui/year/YearScreen.kt`. Use one measured day-label gutter, then twelve equal columns with identical spacing in header and body. Lay out JAN–DEC over rows 1–31. Measure the widest label at current scale. Fall back to month numbers with full spoken names, then stacked digits if needed. Let row height grow and reduce gaps before clipping text. Keep all columns inside the safe width and use the existing vertical scroll.

Check `YearMonth.lengthOfMonth` before constructing a date. Reserve a blank equal-width spacer for each impossible coordinate with no click, focus, tag or description. Reuse YearDayCell, statusFor and dayDescription. Preserve recorded values even after a clock rollback, slashed missing, dark unrecorded future, rating 1 and the neutral event ramp. Keep the Months legend, included days and one-decimal mean or distinct days and exact occurrences.

**Acceptance and tests.** In Device `ui/year/YearScreenTest.kt` check bounds for January and December, aligned February headers and day labels, 31 rows, no horizontal pan, 365/366 unique valid dates and no February 30, April 31 or common-year February 29. Open leap day, December 31 and a future date. Compare descriptions and selected dates across layouts. In Device `ui/year/YearInspectTest.kt` open an event-only date from the transposed grid and return to the same visible row. Retain JVM `ui/year/YearViewModelTest.kt` coverage for missing, future, recorded and invalid states. Verify an event-only leap day changes no metric mean.

## Verification gate for each implementation PR

Follow [AGENTS.md](../AGENTS.md). Use only synthetic records. Run targeted tests, then from the repository root run

~~~sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleDebugAndroidTest
./gradlew :app:connectedDebugAndroidTest
~~~

The first command compiles the instrumentation APK. Execute the second on a suitable device or emulator or record deferral to instrumentation CI. Report named tests executed, latest head SHA, CI link and pending device work. Repeat after substantive fixes. Require passing latest-head CI and relevant device evidence before review.

| Device check | Evidence to attach for affected screens |
| --- | --- |
| Galaxy S24 portrait, default scale | Record OS, safe viewport in dp, font scale and bar insets. Capture collapsed/expanded Today, contextual Undo, both selected tabs and both grids. Time three ratings plus Save under ten seconds. Check Save visibility, stable event bounds and both rules. |
| Compact fit | For 365 and 366 days record first and last cell bounds against the visible safe area at scroll zero, column count and required scroll distance in both modes. Explain any overflow. |
| Narrow width (320 dp), enlarged and maximum system text | Use long custom labels, all archived and many event rows. Verify readable reflow, all twelve month columns, aligned headers at row 31, reachable Save, Undo, layout switch and day controls. Check gesture and three-button navigation, cutouts and keyboard insets. |
| TalkBack and keyboard focus | Traverse toggle and Daily records separately, manage archived types, hear event feedback and Undo, switch layouts, inspect a date and return. Verify focus order and contrast, spoken date, current selection, value or missing/future state, skipped holes and 48 × 48 dp alternatives to tiny pixels. |

## Boundary and follow-up

No schema, aggregation, metric definition, palette, Rhythm, notification or unrelated refactoring work. Keep Inspect presentation unchanged. Schedule a separate future Inspect refinement to distinguish navigation buttons, improve timestamp readability and clarify edit/delete affordances. Stop at 2.4 review before starting 3.1.
