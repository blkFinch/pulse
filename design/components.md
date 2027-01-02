# Pulse components and states

Use [the design system](DESIGN.md) and [tokens](tokens.json) with the [product spec](../spec.md). Array index zero maps to rating 1. A skipped rating has no palette index.

## Today and Capture

For the 1.3.1 visual refinement, use a single black background and built-in monospace styles. The PULSE wordmark and date keep 16 dp side gutters. TODAY and YEAR occupy the first two thirds of the folder row. Bottom-align both tabs above one continuous full-width 2 dp warm-white baseline. The selected warm-white tab with dark text meets the rule without a gap. Keep the last third empty.

Today keeps three equal average columns and aligned history squares on the black canvas. Place a 2 dp warm-white divider edge to edge immediately below the summary actions, including on empty and event-only days. Expanded history follows the divider and precedes capture. Do not add metric separators, side borders or another rule.

In both manual and dedicated capture, each rating row has five equal blocks with zero gap, spanning the safe content width. Keep its metric label and selected descriptor inside 16 dp gutters. Save is full width, with its label and time inside the same gutters. The dedicated entry does not show the Today tab, averages or history.

**Daily averages.** Use three equal columns in Mood, Energy, Libido order. Show each mean to one decimal. Below each mean, draw one small square per check-in, oldest first. Keep a missing slot for a skipped metric so the columns correspond. Exclude events from the strip. Show the check-in count and latest check-in time in a single expandable row. With no check-ins show “No check-ins today” and omit the time. Keep event history accessible even on event-only days. Place a separate Daily records action beside the count/time toggle above the divider. Wrap at narrow widths. Open Inspect even on empty days.

**Rating row.** Put the metric name above five solid, equally sized blocks ordered low to high. Leave the blocks free of glyphs, numbers and checkmarks. Use the same five colors in Capture, Today history and Year.

| Rating | Mood | Energy | Libido |
| --- | --- | --- | --- |
| 1 | Very low | Exhausted | Absent |
| 2 | Low | Low | Low |
| 3 | Neutral | Moderate | Moderate |
| 4 | Good | High | High |
| 5 | Excellent | Very high | Very high |

| State | Appearance and interaction |
| --- | --- |
| Empty | All five blocks are full height and intensity. The space beside the label stays empty. |
| Selected | Keep the chosen block full height. Dim its four siblings to about 48% opacity and inset their painted area by 5 dp at top and bottom. Keep hit areas unchanged. Show “4 · Good” beside Mood for rating 4. |
| Changed | Tap a different block to replace only that row. Tap the selected block again to clear it. Keep adjacent rows stationary. |
| Accessible | Announce the group, score, descriptor and selected state, for example “Mood, 4 of 5, Good, selected”. Expose the clear action. Wrap the description at large font sizes. |

**Save check-in.** Use a full-width light key with dark text and a trailing time. Disable it on an empty draft. A single selection enables Save. Persist only selected values, leaving others null. Prevent duplicate submission while saving. Confirm success and return as specified. On failure keep the draft and offer retry. No note or confirmation step.

**Log event.** Use neutral keys with centered, wrapping names. Start with three columns and use fewer for long labels or large fonts. Add rows in user order. Never hard-code six positions. One tap creates one occurrence even when Save is disabled. Keep drafts intact. Reserve space above the keys for polite feedback with name, local time and Undo. Respect the accessibility timeout and keep keys stationary. Undo targets the indicated occurrence even after repeated taps. Allow timestamp correction in Inspect.

Place Event types beside Metrics in Settings. Open a separate view for create, rename, reorder, archive and reactivate. Explain duplicate active names inline. Preserve historical entries after archive. With no active types, keep Settings → Event types available and direct users there from the empty state.

## Year

Keep year navigation, Metrics / Events and the selected metric or event above the grid. Use a secondary text action with a 48 dp minimum target and visible focus. Show “Show months” in Compact and “Compact view” in Months. Preserve year, mode, metric, type and date across switches.

- **Compact** opens first. Fill left to right from Jan 1 with 365 or 366 dates without month padding. Start with 14 columns and 3 dp gaps. Adapt density for portrait fit, allowing vertical scrolling for legibility. Omit the legend, duplicate title and annual summaries.
- **Months** places January through December across twelve equal columns and days 1–31 down the left. Keep headers aligned, abbreviate to fit and expose full spoken names. Scroll vertically only. Leave impossible dates as holes without semantics. Include the ordered key and two left-aligned summary values here.

- **Events** includes archived types. Use the neutral count ramp labeled 1, 2, 3, 4, 5+. In Months report distinct logged days and the exact occurrence total. Six occurrences still contribute six. A blank means no record.
- **Missing** uses a gray square with a diagonal slash. **Future** uses a dark solid recess. **Invalid** has no cell. Never substitute rating 1 for missing data.
- Tap a date to open Inspect. Provide full-size date navigation and an Open day action as an alternative to targeting tiny pixels. Announce date, selected metric or event, and value or state. Example “February 29, 2028. Energy. No data.”

## Inspect

Show the date, three daily means and per-metric counts. Plot observations at their recorded times as discrete marks. Put events on a shared time axis with a separate marker lane. Highlight the originating event type by shape and label and list its exact count and times. Keep markers and rows available with no ratings.

Below, list all entries oldest first with times, values and descriptions. Make coincident events individually reachable. Offer edit and delete on the entry. Update the detail, summaries and plots after a change. Keep time correction policy aligned with the product spec as its open questions are resolved.

## Rhythm

Use 7 / 30 / 90 days above the plot, default 30 including today so far. Offer 1 / 2 / 4 hour intervals, default 2. Start with all three series visible. Use the series token colors with circle for Mood, square for Energy and diamond for Libido. Repeat those shapes in the legend, cursor and readings. Toggle independently while keeping at least one visible.

1. Split recorded local time into buckets beginning at midnight, inclusive at the start and exclusive at the end. Compute each metric’s mean and count from its own non-null raw samples. Explain in chart help that days with more samples carry more weight.
2. Use a shared 1–5 axis and a stable 00–24 horizontal scale. Plot each mean at the bucket midpoint. Thin the tick labels when space is tight. Keep the grid faint.
3. Draw a shape-preserving monotone cubic curve (PCHIP) through each uninterrupted run of populated buckets. Keep every segment within its endpoints. Use a straight segment for two points and a single marker for one. Break the line at every missing bucket. Do not connect across midnight.
4. Snap touch and previous / next buttons to whole buckets. Show the interval and each visible metric’s actual mean and sample count. The curve is a visual guide only. Never derive a reading from its height between centers.
5. Show “—” and “0 samples” for a gap, “Hidden” for a disabled series, and “No samples in this range” for an empty chart. Expose equivalent readings without requiring a drag gesture.

For example, Mood samples 2 and 4 in 08:00–10:00, no samples in 10:00–12:00 and one 5 in 12:00–14:00 produce two disconnected points at 09:00 and 13:00. The cursor at 11:00 reads no data.
