# CLAUDE.md

Guidance for Claude Code when working in this repository.

## Project

EAShell — a JavaFX 17 desktop launcher for shell commands. The user stores named *scripts*
(working directory + ordered list of commands, optionally grouped), runs them with one click,
answers prompts via stdin, and sees each script's state, commands and merged stdout/stderr in one
place. Scripts persist to a JSON file under the user's profile; UI preferences (theme, console font, window
geometry...) to a separate `settings.json` beside it.

~5800 lines (wc, incl. comments), 40 classes, English + Ukrainian UI, no framework beyond JavaFX + Gson. Single-window, no network, no database.
Also ships as a self-contained Windows app-image (`scripts/package.ps1` → jpackage) that needs no
system Java.

### Documentation map

| Document | Contents |
| --- | --- |
| [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) | How it works today: packages, threading model, persistence, styling, extension points |
| [`docs/IMPROVEMENTS.md`](docs/IMPROVEMENTS.md) | Defects and technical debt, P0–P3, with exact call sites. Items 1–22 are the original review; items 23–32 came out of the v2.0.0 verification pass (regressions in that release); items 33–34 (CRLF output erased, quotes stripped from Windows commands) were found and fixed in v2.3.0; items 35–39 (failures shown as success, processes outliving the window...) in v2.5.0; item 40 (programs killed without a chance to save) in v2.6.0. All sets are now mostly fixed — see its status table for exactly what's still open |
| [`docs/ROADMAP.md`](docs/ROADMAP.md) | Feature designs (groups, stdin, packaging, output quality) — most are now implemented; §8 tracks what's done vs. still open, plus what's deliberately out of scope |
| [`docs/PACKAGING.md`](docs/PACKAGING.md) | jpackage runbook — shipping without requiring Java on the target machine; app-image done, MSI not yet (needs WiX) |

**Check `IMPROVEMENTS.md` before "fixing" anything** — the issue may already be fixed (check its
status table first) or already catalogued with a call site and a suggested approach. **Check
`ROADMAP.md` before designing a feature** — it may already be built, or the design decision (and the
traps) may already be recorded, including features that were deliberately rejected.

## Commands

```bash
mvn clean javafx:run      # run from source (fastest feedback loop)
mvn clean package         # → target/EAShell-<version>.jar + target/libs/ + target/EAShell.exe
mvn test                  # JUnit 5; model/ and service/ have real coverage (ScriptRunTest runs real commands)
mvn -q compile            # syntax check without packaging
powershell -File scripts/package.ps1   # portable app-image + ZIP into dist/ (or build-portable.cmd / run.cmd)
```

The Windows `.exe` from `mvn clean package` is produced by launch4j-maven-plugin and still requires a
system JRE 17+ — it's kept for that use case. `scripts/package.ps1` produces a separate,
bundled-runtime `target/dist/EAShell/EAShell.exe` that needs no Java installed at all.

There is no linter or formatter config. CI is GitHub Actions: `.github/workflows/ci.yml` (`mvn package`
on Windows for every push/PR) and `release.yml` (publishes a release on a `vX.Y.Z` tag).

## Architecture in one screen

```
App (Application)
 ├── SingleInstanceLock ............. FileChannel lock, checked before anything else builds
 └── MainWindow ..................... composition root; owns ALL coordination
      ├── ScriptRepository ......... in-memory List + Gson ⇄ %USERPROFILE%\.eashell\eashell_data.json
      ├── SettingsRepository ....... AppSettings ⇄ settings.json (same dir); applied by applyVisualSettings
      ├── GroupNotesRepository ..... user group notes ⇄ group_notes.json (script notes live on ScriptEntry)
      ├── linkedProjects ........... eashell.json per linked project → ProjectFile.load; ProjectFileWatcher reloads
      ├── runs ..................... Map<scriptId, ScriptRun>: the latest run of each script, FX thread only
      ├── executorService .......... bounded pool (8), daemon threads, runs ProcessRunners
      ├── ScriptListPanel .......... left: search, groups of ScriptRows (StateMark), running count, ⚙ ?
      │                              - it is the navigation: the selected script is shown on the right
      ├── ScriptPanel .............. right: one script - actions, CommandSteps, ConsoleView, answer field
      └── dialogs/ ................. ScriptDialog, NoteDialog, SettingsDialog, HelpDialog, Dialogs (messages)

ProcessRunner (pool thread) ──Platform.runLater──► ScriptRun (state, steps, ConsoleBuffer) ◄──observed── UI
```

Two rules that govern every change here:

1. **`MainWindow` is the only mediator.** Components never call each other or the repository; they get an
   `Actions` interface (or a `Consumer` / `Runnable`) in their constructors, which `MainWindow`
   implements. Keep it that way — new coordination logic belongs in `MainWindow`, not in a component.
2. **`ScriptEntry.id` (a UUID) is the primary key, not `name`.** `equals`/`hashCode` are id-based, and
   both the list's rows and `MainWindow.runs` are keyed by id. `name` is display-only and never
   validated for uniqueness beyond the add/edit dialog's own check. Anything that constructs a new
   `ScriptEntry` for an *existing* script (edit flows, migrations) must carry the original id forward
   — minting a fresh one silently orphans whatever was keyed by the old one.

## Threading — read this before touching `ProcessRunner`

| Thread | Role |
| --- | --- |
| JavaFX Application Thread | the only thread allowed to touch widgets |
| Runner thread (per script) | `ProcessRunner.run()`: sequential command loop, blocks on `waitFor()` |
| Reader thread (per command) | drains the merged stdout+stderr stream of *its* process |
| Stop thread (per stop) | `ProcessStopper.stop`: Ctrl+C, up to 5 s, then by force; **not** a daemon, so the JVM outlives the window until the processes are gone |

- **`ScriptRun` is the boundary.** It holds no widgets and is touched on the FX thread only;
  `ProcessRunner` reports into it through `report(...)` / `flush()`, which hop over with
  `Platform.runLater` and keep the order (a command's last lines before "command finished"). The UI
  listens to `revisionProperty()`. Never hand a widget to `ProcessRunner` again.
- Every report names its runner, and `ScriptRun` ignores one that isn't the current runner: after
  "stop while waiting, start again" the old one still gets its turn in the pool.
- Output is throttled, never pushed raw: collected in `pending` and handed over at most every
  `UI_UPDATE_INTERVAL_MS`. The hand-over is scheduled by the *first* character, not by the next
  chunk — otherwise a prompt without a newline would never show up. `ConsoleBuffer` keeps the last
  `MAX_CONSOLE_LINES` lines. All numbers live in `Constants.java`.
- `ProcessRunner.running` is the cooperative cancellation flag. Preserve the `running` checks in the
  command loop **and** the one right after `pb.start()` (stop may come in between).
- **Stopping goes from the top down, then looks again.** Killing a child first lets the shell go on
  to the next program of the same line; and a shell may start one more program while the processes
  are being listed. Both were real bugs (item 39) — don't "simplify" `ProcessStopper.destroy`.
- **Stopping asks first** (item 40): a helper PowerShell sends Ctrl+C into the command's hidden console.
  It can't when EAShell shares that console (`mvn javafx:run` from a terminal): then programs are
  killed at once, so check soft stopping with a packaged build or `javaw`. A command is finished only
  when its stop thread is, not when its shell is — npm's shells go first.
- **The exit code decides success.** `EXIT_WITH_CODE` is appended inside the PowerShell script block
  and must stay on a line of its own; its `NativeCommandError` branch is for `2>&1` (item 35).

## Conventions

- **Java 17**, UTF-8 sources, 4-space indent, no wildcard imports except where already present.
- **No FXML, no scene builder.** All UI is constructed programmatically. Don't introduce FXML for a
  single component — it would split the layout across two idioms.
- **All colours and CSS go through `src/main/resources/styles/app.css`.** Colors are custom
  properties on `.root`, referenced by every rule that needs them — never hardcode a hex value in a
  component class. Components apply looks via `node.getStyleClass().add("some-class")`, not
  `setStyle(...)`; hover, focus and the scripts' states are CSS (pseudo-)classes.
- **What the colors mean** (roles are listed at the top of `app.css`): mother-of-pearl (`-pearl-*`)
  only for what is alive — the running command, its mark, the button that starts one; coral
  (`-fail`) only for failure and deletion. Used anywhere else they stop meaning anything. A state is
  recognizable by its *shape* (`StateMark`), color only helps. The shell imprint stands only where
  there is nothing to read, never under output.
- **Every dialog goes through `Dialogs.setUp(...)`.** A `Dialog` owns its own `Scene` and does not
  inherit the main window's stylesheet; `setUp` binds it to app.css **plus the active theme** and
  styles the buttons. Never add `app.css` by hand: that dialog would ignore the theme.
- **Themes are palette-only.** `app.css`'s `.root` block is the default (Amethyst) palette;
  `styles/themes/*.css` only redefine those custom properties. So **no color literal in any rule**
  — add a property to `.root` (and to every theme file, or it inherits Amethyst's value) instead.
  The one exception is the theme pictures in Settings (`.swatch-*`): change them with the palettes.
  `Daylight` is light, so its pearl is dark: text on pearl uses `-on-pearl`, not `-text`.
- **Icons are `components/Icons`** (SVG paths colored by CSS), never emoji.
- **All sizes and timeouts go in `Constants.java`** (geometry that only one component draws with may
  stay there as a named constant); **every text a user reads goes in the
  translation bundles** (`src/main/resources/i18n/messages.properties` = English base,
  `messages_uk.properties` = Ukrainian), looked up with `I18n.t("key")` / `I18n.t("key", args)`.
  No magic numbers or literal UI strings in components. A new key goes into **every**
  `messages*.properties` file — `I18nTest` fails the build otherwise. In a value that has a `{0}`
  placeholder an ASCII `'` must be doubled (`''`); Ukrainian text uses `’` instead.
- **Dialog buttons: `DialogButtons.ok()/action(text)/cancel()/close()`, never `ButtonType.OK`.**
  JavaFX's own button text has no Ukrainian translation. Name the main one after what it does
  ("Save", "Delete"). Plain messages and questions: `Dialogs.message(...)` / `Dialogs.confirm(...)`,
  never `Alert`.
- **The UI language is fixed per session** (`App.start` reads it from `settings.json`); changing it
  in Settings asks for a restart. Adding a language = one `messages_<code>.properties` + one
  `Language` enum constant, no other code.
- Doc comments in the UI package use ASCII box drawings of the widget tree. Match that style when
  adding a component — it is the codebase's house documentation format.
- Class-level comments are in English; `util/UI.md` and `util/style_guide/` are in Ukrainian and
  describe the window as it was before v2.5.0 — historical design notes, neither the current widget
  tree nor the current styling. Keep new code comments in English.

## Gotchas that will bite

The four P0s found in the v2.0.0 verification pass (`\r` handling, `stop()` blocking the FX thread,
group re-run stacking dialogs, queued scripts shown as running) were all fixed in v2.0.1 — see
`docs/IMPROVEMENTS.md` items 23-26 for exactly what changed if you're touching that code again.

Still-open traps:

- **Cleanup only runs from the window's close button** (`primaryStage.setOnCloseRequest`), not from
  `Platform.exit()` or an OS-level shutdown — item 13. `SingleInstanceLock` release doesn't depend on
  this though: OS file locks are released on process exit regardless of how it exits.
- **`MainWindow.runs` keeps finished runs too** (their output stays readable), so "is it running" is
  `ScriptRun.isActive()`, never `runs.containsKey(...)`. Active includes waiting and stopping.
- **Scripts that run but are in no list any more** (deleted, their project unlinked or their entry
  removed from `eashell.json`) stay listed as "orphans" until they end — otherwise nothing could
  stop them. `refreshScriptList` handles it; keep that when changing the list.
- **`ConsoleView` is a `ListView` with its own selection, copying and scrolling.** JavaFX 17 guesses
  the length of a list with wrapped lines: `settleAtEnd` and `holdPlace` look odd because of that.
  After touching them check by hand: output arriving while you read above, a full buffer
  (5000 lines), a narrower window, `To the end`.
- **Linked scripts (from a project's `eashell.json`) are read-only and never persisted.** They come
  only from `ProjectFile.load`, carry `linkedSource` (transient — Gson must never write them to
  `eashell_data.json`), and their ids are derived from (file path, name), not random — keep it that
  way or every live reload orphans running linked scripts. Never link or run anything
  automatically: linking is the user's explicit action. Format and agent note: `docs/AI_AGENTS.md`;
  keep `docs/eashell.schema.json` in sync with `ProjectFile` when the format changes.
- **Editing a script must carry its id forward** — see rule 2 above. `ScriptDialog.extractScriptEntry`
  is the one place this is currently handled correctly; don't add another `new ScriptEntry(...)` call
  for an edit path without doing the same (`ScriptEntry.copy()` keeps it).
- **A restart is a stop plus a start in `onRunChanged`**, once the old processes are gone — starting
  right away would find the dev server's port still taken.
- **The running command's sheen is animated at `SHIMMER_FPS`**, and not at all while the window is
  minimized: at full frame rate it cost a quarter of a CPU core for as long as a dev server ran.
- **Maven may not be on PATH here** — it exists only as a wrapper distribution under
  `~/.m2/wrapper/dists/`. `scripts/package.ps1` needs nothing preinstalled: it looks for a JDK 17+
  and Maven in the usual places and, failing that, downloads them into `.tools\` (git-ignored) —
  keep it that way, a fresh clone on a machine with no Java must still build. There's still no `mvnw`. The JDK at `C:\Program Files\Java\jdk-17` is a full JDK
  with `jpackage`/`jlink`.
- **The data dir is resolved once, in `util/AppPaths`** (v2.1.0): `-Deashell.data.dir` override →
  portable mode (`portable.txt` next to the exe/JAR, folder writable → `<app dir>\data`) →
  `%USERPROFILE%\.eashell`. Never build a data path from `user.home` directly — go through
  `Constants.DATA_DIR`. The marker name lives in both `AppPaths.PORTABLE_MARKER` and `package.ps1`.
- **Diagnosing a packaged build:** the jpackage launcher runs the JVM as a *child* process, so the
  process you started looks dead (5 threads, 8 MB, no window handle) while the real app runs beside
  it. `docs/PACKAGING.md` §3 has the correct check.

## Files not to touch

- `eashell_data.json` (repo root, legacy) and `%USERPROFILE%\.eashell\eashell_data.json` (current
  location), and `EAShell\data\eashell_data.json` inside any portable copy — the user's real script list with real local paths. Git-ignored. **Never read, edit,
  commit, or use its contents as example data.** If you need fixture data, invent it. The same
  applies to `settings.json` and `group_notes.json` beside it. To run the app against fixture data, pass
  `-Deashell.data.dir=<some temp dir>` — that also keeps the single-instance lock separate.
- `target/`, `dist/`, `.tools/` — build output, the installed portable app (with the user's data in
  `dist/EAShell/data/`), and downloaded JDK/Maven.
- `dependency-reduced-pom.xml` — stale leftover from a removed shade plugin; it does not affect the
  build. Delete it as its own change, don't edit it.
- `.idea/` — IDE state.

## Versioning

`pom.xml` `<version>` is the **only** place the version is written (v2.2.0, item 17) — Launch4j,
the About tab, `package.ps1` and the release workflow all derive from it. Never hardcode it anywhere.

Releasing: bump `<version>`, add `docs/release-notes/vX.Y.Z.md`, commit, push, then
`git tag vX.Y.Z && git push origin vX.Y.Z`. `release.yml` builds the portable ZIP and publishes the
GitHub release; it fails fast if the tag doesn't match the pom.

Commit messages in this repo follow `vX.Y.Z <short description>`.
