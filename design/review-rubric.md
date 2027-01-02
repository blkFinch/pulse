# Reviewing Pulse UI changes

Review the affected states for each PR. Use synthetic records in previews, screenshots and tests. Start with [DESIGN.md](DESIGN.md) and the relevant [component](components.md). The [spec](../spec.md) defines functional acceptance.

## Before coding

Identify the screen, entry path, data states and existing components to reuse. Pick one ordinary state and one awkward state to render. If a behavior is undecided in the spec, call it out separately from visual choices.

## On a phone

Start at Galaxy S24 portrait size. Repeat at a narrow width and with large system text. Check that the keyboard, system bars and feedback messages leave controls reachable. Use TalkBack to complete selection and inspect a reading. Compare the hierarchy against the [reference](prototypes/pulse.html) at a similar width.

For Today and Capture 1.3.1, compare the connected tab and the two uninterrupted 2 dp rules against the approved [Today mockup](../plans/references/today-1.3.1.png). Confirm each rating strip meets the safe left and right edges, all five blocks touch, the Save surface matches that width, and selecting a rating changes paint without moving hit bounds. The reference data is synthetic; verify app data and accessibility from the real Compose screen.

| Try this | Expected result |
| --- | --- |
| Open a reminder and save three ratings | No previous averages in the way. Three taps plus Save in under ten seconds. |
| Select 4 for Mood, then tap 4 again | Full-height selected block and “4 · Good”, then no selection. No checkmark. Save disables. |
| Select only Mood and tap Meal twice, then Undo once | One Meal remains. Mood stays selected. Saving leaves Energy and Libido null. |
| Create a long event name and reorder it | Label wraps, stays centered and remains reachable. Other keys keep user order. |
| Open Daily records with a partial draft, then return | Inspect opens today. Back restores the draft, expansion and scroll. Settings still offers Event types with every type archived. |
| Switch from fresh Compact to Months and back | Compact prioritizes pixels. Months fits twelve columns without lateral scrolling and exposes the legend and totals. Selection survives both switches. |
| Inspect a year with a leap day, missing observations and future dates | Valid days are reachable in both layouts. Missing, future, invalid and low ratings look different. |
| Record LBRP twice on one day and once on an event-only day | Both grids mark the same two dates. Months shows two days and three occurrences. Inspect lists the event-only timestamp with blank ratings. |
| Enter Mood 1 and 5 on day one, then 5 on day two | Annual mean is 4.0. If all three fall in the same time bucket, Rhythm reads 3.7 with three samples. |
| Compare 01:59 and 02:00 at two-hour resolution | Different buckets. Gaps stay open and the cursor reports actual counts. |
| Hide one series and step through a gap in another | Hidden and missing have different labels. Scales stay fixed. |

## PR evidence

- Attach a normal and edge-state render for changed surfaces when available. Identify viewport, font scaling and what was tested on a physical device.
- Call out clipping, lost drafts, invented values, ambiguous selections and inaccessible actions before considering polish.
- Tune density, spacing and type against the phone. Explain any lasting change to a shared rule and update its source alongside the implementation.
- State what remains untested. A browser mockup cannot establish Android accessibility, performance or capture time.

## Suggested coding-agent handoff

> Read spec.md and design/DESIGN.md before implementing UI. Use design/tokens.json and the relevant states in design/components.md. Treat design/prototypes/pulse.html as a visual reference. Implement the requested milestone in native Compose. Review the rendered result against design/review-rubric.md. Report the states you verified, any deliberate deviations and any checks that still need a device.
