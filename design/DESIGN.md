# Pulse design system

Pulse should feel like a small instrument you can read at a glance. Open it, record how you feel in under ten seconds, and leave. When you come back to look for patterns, the same colors and ordering should make the history familiar.

## Start here

| Question | Reference |
| --- | --- |
| What must the app do? | [Product spec](../spec.md) governs behavior, data, privacy and scope. |
| What should it look like? | This document governs visual decisions. [Components](components.md) describes screen states and interaction. |
| Which values should I use? | [Tokens](tokens.json) defines the baseline palette, sizes and type roles. |
| How does it feel? | Open [the interactive reference](prototypes/pulse.html) in a local browser after checkout. It works offline. |
| How do I review a change? | [Visual review](review-rubric.md) gives repeatable scenarios and a PR checklist. |

This is a first implementation baseline. Preserve the hierarchy, interaction rules and meaning of the data. Tune type size, spacing, chart height and column count on a phone. If a shared choice changes, update the relevant token, documentation and reference together. Record deliberate deviations in the implementation PR.

For Today and its shared capture form, the approved visual refinement in [milestone 1.3.1](../plans/01-working-capture.md#131-today-and-capture-visual-refinement) supersedes the initial sans-serif, charcoal grouping, inset rating strips and matching tab fill below. Use one black canvas, warm white text, compact system monospace, a connected white Today tab and full-width uninterrupted rating strips. Keep all rating colors and selection behavior from the component guide. This refinement applies to Today and Capture only; later screens retain their documented baseline until their own design work.

## Visual language

- **Surfaces do the grouping.** The 1.3.1 Today and Capture screens use a single black canvas. Other surfaces may use the near-black and charcoal tokens where their screen guidance calls for them. Fill the available width. Use square edges, flat fills and space between controls. Leave out decorative frames, shadows, gradients, pills and floating cards.
- **Color carries data.** Keep navigation, Save and event keys neutral. Reserve saturated colors for samples and series. Within each five-step rating palette, perceived lightness must increase strictly with score. Check relative luminance in sRGB and inspect the tiny history squares in grayscale. Use the same order in Capture, Today and Year. A brighter libido pixel means greater intensity. Avoid success, failure and goal language.
- **Align to the left.** Anchor headings, tabs, metric labels and numerical readouts to their column. Center event names and short segmented controls. Right-align supporting times and selected descriptions when space allows.
- **Use sturdy system type.** Today and Capture use Android's built-in monospace family with the existing compact type sizes and weights. Other screens use Android's system sans-serif with tabular figures where available. Use the nearest available weight. Reserve tracked uppercase for short section labels, tabs and Save. Use sentence case for metric names and supporting text.
- **Keep feedback local.** A selection changes its own row. A saved event offers Undo. An empty metric displays an em dash with a spoken explanation. Avoid confetti, streaks, scores for the whole day and unsolicited interpretations.

## Screen hierarchy

Place Pulse and the local date above three equal, left-aligned folder tabs. The active tab flows into the panel with the same fill. Inactive tabs share the darker shell. No underline or outline for selection. Keep a visible keyboard focus indicator and native accessibility feedback.

| Surface | First read | Next action |
| --- | --- | --- |
| Today | Three daily means and the sequence of observations | Set any ratings, save, or log an event independently |
| Capture from a reminder | Empty rating controls | Save and return to the previous activity |
| Year | A field of days for one metric or event type | Change layout or inspect a day |
| Inspect | One date, measured values and event times | Review or correct an entry |
| Rhythm | Three waves on one fixed scale | Compare a time interval and its sample counts |

Today hosts the manual capture controls. Capture is the primary task in the spec. A reminder opens directly on those controls without prior averages or a trip through Today. Inspect is a detail destination. Back restores the originating view, selection and scroll position.

## Layout and implementation

Use a 16 dp content gutter and 4 dp between adjacent keys. Let the capture and chart surfaces extend to the edges. Space related labels about 8 dp from their controls and groups about 16 dp apart. Start with 53 dp rating keys. Measure type in sp and dimensions in dp. The browser reference uses a 394 CSS pixel canvas for comparison only.

On Today and Capture, rating keys have no horizontal gap and extend to the safe content edges. Keep the gutter on labels, descriptions, errors and Save contents. Use a 2 dp warm-white folder rule and a 2 dp full-width divider below the Today count/time row.

Keep interactive targets at least 48 × 48 dp. Respect system insets. Wrap text or reflow groups before reducing legibility. Allow vertical scrolling and keep Save reachable ahead of an arbitrarily long event list. For dense plots and grids provide full-size alternate controls. Support enlarged text and TalkBack throughout.

In Compose, translate the JSON values once into named theme roles. Keep rating palettes separate from chart series colors. Pass nullable ratings, counts and callbacks into stateless controls. Share the capture form across both entry paths. Render charts from the same data used by accessible readouts. No runtime JSON loader, web view or remote font is needed.

## Using the prototype

Open Today, tap a swatch twice, then select only Mood and log Meal. Try adding a custom key. In Year, change the metric. In Rhythm, drag across the plot or step through intervals and toggle a series.

The demo uses invented observations, a fixed clock and in-memory changes. Reload to reset. It illustrates the compact metric grid and two-hour chart. It stays on Today after Save and illustrates adding a key inline. In Android, a successful manual save clears the draft and refreshes Today. Saving from a notification returns immediately to the previous activity. Keep event management separate.

The demo omits notification entry, month rows, event history mode, full Inspect, other bucket widths and settings. Its small calendar targets require an accessible alternative in production. Never copy its synthetic data, temporary zero sentinel or storage logic into the app.
