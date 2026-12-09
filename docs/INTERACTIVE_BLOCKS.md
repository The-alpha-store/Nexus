> **Superseded.** The component schema is now versioned and unified; see [RICH_CONTENT.md](RICH_CONTENT.md). The shapes below still parse (they are accepted as aliases), but several components can now be used in one reply and nested with `children`.

# Interactive blocks in replies

A reply can embed ONE small interactive element in a fenced block whose language is `ui`. The block holds a single
JSON object. The model only supplies data; the app validates it (unknown types, oversized or malformed JSON are
rejected) and draws it with native Compose. A block that doesn't validate is shown as an ordinary code card.
Nothing in a block is ever executed, and only http/https/mailto links can be opened.

| type | purpose | fields |
|---|---|---|
| `choices` | tap-to-reply options; the tapped text is sent as your next message | `options` (max 8) |
| `quiz` | question with instant feedback | `question`, `options`, `correct` (index), `explanation` |
| `chart` | bar / line / pie | `kind`, `title`, `labels`, `series:[{name,values}]` |
| `steps` | step-by-step walkthrough with Back/Next | `title`, `steps:[{title,body}]` (body is Markdown) |
| `flow` | flow diagram (layers by dependency) | `nodes:[{id,label}]`, `edges:[{from,to,label}]` |
| `callout` | info / warning / success / error note | `tone`, `title`, `body` |
| `expandable` | collapsible section | `title`, `body`, `open` |
| `radio`, `dropdown` | pick one | `label`, `options`, optional `submit` |
| `slider` | pick a number | `label`, `min`, `max`, `step`, `default`, `unit`, optional `submit` |
| `switch`, `checkbox` | yes/no | `label`, `default`, optional `submit` |
| `button` | `action`: `send` (value is sent as a message), `copy`, or `open` (safe URL) | `label`, `action`, `value` |

`submit` adds a button that sends `"<label>: <value>"` as your next message, so the model can act on the answer.
Component state (a selected answer, a slider position) survives scrolling and streaming.

## Try it
Ask: "Quiz me on Kotlin coroutines", "Show me a bar chart of these numbers", "Walk me through setting this up step by
step", or "Let me pick between options A and B". Example of what the model sends:

    ```ui
    {"type":"choices","options":["Refactor first","Add tests first","Just fix the bug"]}
    ```

## Not included (needs new dependencies)
Inline images (Coil), LaTeX (a math renderer), maps and video. They can be added later as separate, deliberate changes.
