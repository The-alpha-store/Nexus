# Rich content: architecture, findings and integration

This replaces the single-purpose ```ui renderer with one validated, versioned component pipeline. It was built from
13 visual tests of the previous renderer (screenshots) plus a read of the code; each failure below is tied to its cause.

## 1. What was wrong (screenshot → root cause → fix)

| # | Visual result | Root cause in the old code | Fix |
|---|---|---|---|
| 1 | `<u>text</u>` printed literally | `INLINE_TOKEN` regex had no HTML tags | `InlineParser` (scanner) handles `<u> <ins> <sub> <sup> <mark> <b> <i> <s> <br>` |
| 2 | LaTeX shown as raw `$…$` / `$$…$$` | no math support at all | `Latex` parser; inline → styled spans, display → `MathBlock` layout (fractions, limits, bars, roots) |
| 3 | Tables shown as raw pipes | separator regex required **two** dashes, so the valid `:-:` row failed; one table ended up as text | `MdParser.parseTable` accepts `:-:`, pads/trims rows, handles `\|` and `` `a|b` `` |
| 4 | `![alt](url)` printed as `!` + link | image syntax unsupported | `MdNode.Images` → `ImageList` (Coil), gallery, tap-to-zoom viewer, http(s) only |
| 5 | line / pie "couldn't be rendered" | only one chart payload shape (`labels` + `series`) was accepted | `ModelBuilders.chart` normalises labels+series, Chart.js `datasets`, `[{label,value}]`, `{A:1}`, `views` |
| 6, 7, 9 | network panel, form fields and DEMUX switches shown as JSON code cards | the system prompt said "ONE element, at most one per reply", so the model crammed controls into a `steps` body; the renderer then deliberately rewrote nested `ui` fences to `json` (`body.replace("```ui","```json")`) to avoid recursion | prompt rewritten for multiple components + `children`; nested fences in a step/expandable/group body become real child components; `demux`/`mux` are built-in components |
| 8 | one of three expandables raw | strict parse (raw newline / trailing comma in the string) rejected the whole block | `LenientJson` tolerates what models emit; failures show the reason + raw code |
| 10 | quiz = one static question | `quiz` had a single question, no navigation/score | `QuizEngine` + `QuizView`: N questions, previous/next, preserved answers, submit, score, explanations, review, restart |
| 11 | wide tables / diagrams clipped | fixed column widths, one-row horizontal scroll per layer | tables stretch to fit or scroll; flow layers wrap (`FlowRow`); network diagram is a scrollable, zoomable Canvas |
| – | state keyed by the JSON text | two identical components shared state; any edit of the JSON reset it | state keyed `messageId/fence/componentId/field` in a ViewModel-owned store |
| – | `import androidx.compose.ui.input.pointerInput` | wrong package; does not compile | `androidx.compose.ui.input.pointer.pointerInput` |

## 2. Pipeline

```
assistant text ──► FenceScanner ──► RichContentParser.splitBlocks ──► [Markdown | Code | Component(key, parse, raw)]
                                              │
                         ```ui / ```component / ```nexus-ui only
                                              ▼
 LenientJson ─► ComponentValidator (ComponentRegistry specs, aliases, ModelBuilders) ─► RcComponent tree
                                              ▼
                      ui/richcontent/RichComponent  (one branch per type, containers recurse)
                                              ▲
              ComponentDispatcher (pure: defaults, validation, summaries, button effects)
              ComponentStateStore (ViewModel-owned) ◄─ LiveState (Compose-observable view)
```

* **Schema v1** – every component is `{"type", "version"|"v" (default 1), "id" (optional), …props, "children"?}`; one registry,
  aliases for older names (`details`, `select`, `line_chart`, `multistep_form`, …). Unknown props are dropped, text is
  capped, URLs must be http(s)/mailto, depth ≤ 5, ≤ 200 nodes. A bad child becomes an `invalid` placeholder; siblings survive.
* **JSON code vs component payload** – only ```ui fences are components. A ```json fence is always code.
* **Nothing is executed** – payloads are data; there is no script, expression or callback string anywhere.
* **Ids** – author id, else `type-N` in document order, unique per fence (`~2` suffix on duplicates). Stable while streaming.
* **Streaming** – an open fence is `Streaming(typeHint)` → a placeholder. Nothing half-parsed is drawn, so nothing resets; the
  finished block gets the same key and ids, so state already entered is kept. A closed-but-truncated payload is `Invalid`.
* **State** – `ComponentStateStore` (in `AppViewModel`) survives scrolling, recomposition, streaming and rotation.
  Not persisted across process death or app restart (message ids are regenerated on load anyway).

## 3. Component catalogue

**Controls & content:** text, callout, choices, button (send/copy/open/toggle), switch, checkbox, radio, dropdown, slider, textinput
(email/number/pattern/length), datepicker, progress, chips.
**Containers & layout:** group, expandable, step/steps, form (multi-step, validation, local summary), summary (live),
`columns` (alias `grid`; drops to fewer columns on narrow screens), `tabs`/`tab` (selected tab kept in state).
**Data & visuals:** quiz, chart (`bar line area stacked hbar pie donut`, multi-series, value labels, dataset dropdown), `stats`
(KPI tiles with coloured delta), `timeline`, `table` (tap header to sort, numeric-aware; optional filter; stretches or scrolls),
flow, network, image, gallery, demux, mux.

### Markdown & math extras
GitHub alerts (`> [!NOTE|TIP|IMPORTANT|WARNING|CAUTION]`), `<details><summary>`, `==highlight==`, `H~2~O`, `x^2^`, a small set of
`:emoji:` shortcodes (never inside code), and LaTeX `pmatrix/bmatrix/vmatrix/cases/aligned`, `\binom`, `\mathbb`.

## 4. Files

New: `richcontent/` (ChartMath/GridLayout/TableOps, Jv, RichContentModels, ComponentRegistry, ComponentValidator, ModelBuilders, RichContentParser,
FenceScanner, ComponentDispatcher, ComponentStateStore, QuizEngine, DigitalLogic, DiagramLayout) ·
`ui/markdown/` (MarkdownSyntax, Latex, MathUi) · `ui/richcontent/` (RichRuntime, RichComponent, RichBlock, Controls, QuizUi,
ChartsUi, DiagramsUi, MediaUi, LogicLabUi, LayoutUi).
Modified: `Markdown.kt` (renderer on the new parsers; `UserMessageText`, `LinkText`, `containsCodeFence`, fence splitter and
CodeCard usage untouched), `MarkdownComponents.kt` (now only `ChatActions`), `ChatBubble.kt` (passes `messageId`),
`AppViewModel.kt` (`componentStore`), `MainActivity.kt` (provides `LocalLiveState`), `ToolRegistry.kt` (system prompt),
`build.gradle.kts` (Coil, opt-in `ExperimentalLayoutApi`, androidTest deps).
`data/core/UiSpec.kt`: the old `UiSpecParser` is no longer used by the renderer (its tests still pass), but `UrlPolicy` from that file is still used by `LinkText`; move it before deleting the file.

## 5. Dependencies

`io.coil-kt:coil-compose:2.6.0`; test: `androidx.compose.ui:ui-test-junit4`, `ui-test-manifest`, `androidx.test.ext:junit`,
`androidx.test:runner`. No LaTeX or Markdown library: the subset parsers are in-tree and unit-tested.

## 6. Known limits

* LaTeX is a subset (no matrices/aligned environments); unknown commands stay visible as text.
* Markdown is a purpose-built block/inline parser, not full CommonMark (no reference links, setext headings, HTML blocks).
* Diagram zoom is via −/+/Fit buttons (no pinch) so it never fights the chat list's scrolling; the image viewer does pinch.
* Task-list checkboxes in Markdown are display-only; use a `checkbox` component for interaction.
