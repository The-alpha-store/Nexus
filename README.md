# Nexus Forge Studio 2.0

An on-device AI coding agent for Android. It reads, searches, edits, moves and zips the files of a project
(a private sandbox or a real folder you attach), talks to any OpenAI-compatible provider, and can reorganize a
messy project. Jetpack Compose, Material 3, no backend.

This version unifies two earlier branches (`Nexus-AI` and `Nexus-Claude-Enhanced`). Every component was compared
on both sides and the better idea kept, then extended.

## Highlights
- **Agent loop** (`agent/AgentRunner.kt`): one loop for Chat and the Organizer. Retries dropped connections, repairs
  broken tool history, keeps Gemini `thought_signature`s, recovers when a reply is cut off by the token limit, and
  never executes a half-written tool call. Screen updates are throttled to ~25 fps.
- **Tools**: `read_file`, `write_file`, `patch_file`, `list_files`, `search_files`, `move_file`, `delete_file`,
  `zip_project`, `ask_user`, `propose_plan`.
- **`patch_file`**: unique-match edits, tolerant of indentation drift, with a "closest line" hint on failure.
- **Undo**: every run journals its changes; one tap reverts them (newest first). Diff view for every edit.
- **Modes**: Auto, Plan first (no change before you approve), Ask only (read-only, enforced at execution time).
- **Think level** (auto/low/medium/high): sent only to models that understand it (Gemini 3+/4+, OpenAI reasoning).
- **Providers**: multiple profiles, per-model toggles, model discovery with a connection test, keys encrypted with Android Keystore.
- **Organizer**: deterministic project scan, one-tap cleanup wizard with undo, AI reorganize (analyze → plan → approve → execute), paste-a-dump importer.
- **Chat**: grouped turns, folded "Explored" lines, live syntax-highlighted code cards, edit & resend, Continue, slash commands (`/review`, `/fix`, `/tests`…), `@file` mentions, project instructions (`NEXUS.md` / `AGENTS.md` / `CLAUDE.md`), Markdown export, context meter.

## Interactive replies
The model can embed quizzes, tap-to-reply choices, charts, step-by-step walkthroughs, flow diagrams, callouts, sliders and
more in a reply, drawn natively and validated (see `docs/INTERACTIVE_BLOCKS.md`). Markdown links are tappable.

## Folders and permissions
Attach any folder with the system chooser. Turn on **Settings → Storage access → All files access** and attached
folders are opened as plain directories (fast, no Storage Access Framework limits). Paths like `.`, `./src/x` and
absolute paths are normalised, and a wrong path returns the project's top-level entries so the agent can self-correct.

## Design
Composer card in the Copilot/Antigravity style (mode, model and thinking inside the card, context ring, gradient send),
compact 13sp type, grouped inset Settings with segmented controls, slim status pill instead of stock snackbars,
and the Nexus anvil icon everywhere. Errors appear once, in the chat bubble, with a plain-language explanation.

## Build
CI (`.github/workflows/ci.yml`) builds a debug APK on every push. Locally: `./gradlew assembleDebug` (JDK 17).
Unit tests: `./gradlew testDebugUnitTest` (informational in CI; they never block the APK).

### Updates that install over the previous build
A freshly generated debug key per CI run forces an uninstall each time. To avoid that, create a key once:

    keytool -genkeypair -keystore nexus-debug.jks -storepass android -alias androiddebugkey \
      -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Nexus Debug"
    base64 -w0 nexus-debug.jks   # paste into the repo secret DEBUG_KEYSTORE_B64

Optional secrets: `DEBUG_STORE_PASSWORD`, `DEBUG_KEY_ALIAS`, `DEBUG_KEY_PASSWORD`. Release signing uses
`KEYSTORE_B64`, `STORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.

The application id is `com.willykez.nexusforge`. Installing over a build of the earlier "Enhanced" branch keeps your
providers, projects and chats. `scripts/rename_package.py` changes the id/package if you need your own.

## Layout
    agent/       AgentRunner (loop, tool execution, journaling)
    data/        models, tool registry, AI client, provider/settings/project/history stores
    data/core/   pure logic with unit tests: LineDiff, Patcher, Checkpoint, ReasoningPolicy, Heuristics, ErrorHints
    data/workspace/  sandbox + real-folder (SAF) engines, WorkspaceOps (patch/search/undo adapter)
    data/organizer/  analyzer, structure advisor, cleanup executor, dump parser
    ui/          theme, markdown, components (cards, bars, sheets), screens
    viewmodel/   AppViewModel (state, projects, providers, runs, undo)

## Status
The pure-logic layers were compiled and tested with a standalone Kotlin 1.9.24 compiler (34 tests). The Compose and
Android layers were written against APIs proven in the earlier builds but have not been through Gradle yet:
if CI reports a compile error, it is most likely a small one in `AgentRunner`, `AppViewModel` or the chat UI.
