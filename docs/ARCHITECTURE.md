# EAShell — Architecture

> Version described: **2.5.0** · Java 17 · JavaFX 17.0.2 · Maven
>
> Companion documents: [`IMPROVEMENTS.md`](IMPROVEMENTS.md) (defects and technical debt) ·
> [`ROADMAP.md`](ROADMAP.md) (feature designs and what is out of scope) ·
> [`PACKAGING.md`](PACKAGING.md) (shipping without a Java requirement) ·
> [`../CLAUDE.md`](../CLAUDE.md) (contributor quick reference).

---

## 1. What the application is

EAShell is a single-window JavaFX desktop launcher for shell commands. A user stores named
*scripts* (a working directory + an ordered list of shell commands, optionally assigned to a
group), runs them with one click, answers prompts via stdin, and sees each script's state, commands
and combined stdout/stderr in one place. Scripts are persisted to a JSON file under the user's
profile.

There is no server, no database, no network layer, and no framework beyond JavaFX + Gson. The whole
application is ~5800 lines of Java (wc, incl. comments) across 40 classes, with an English and a
Ukrainian UI (§7a).

**Design axes that shaped the code:**

| Axis | Decision |
| --- | --- |
| Persistence | Single flat JSON file under `%USERPROFILE%\.eashell\`, rewritten atomically on every mutation |
| Identity | `ScriptEntry.id` (a UUID) — see §6 |
| Concurrency | One `ProcessRunner` per running script on a bounded thread pool (8) |
| UI construction | 100% programmatic (no FXML), styles in a real CSS resource file |
| Distribution | Launch4j `.exe` (needs a system JRE) **or** a self-contained jpackage app-image (does not) |
| State | One `ScriptRun` per script, held by `MainWindow`; the UI listens to its revision number |

---

## 2. Build and packaging

```
mvn clean package                →  target/EAShell-<version>.jar    (manifest Class-Path: libs/*)
                                     target/libs/*.jar               (deps + the app jar itself, staged by antrun)
                                     target/EAShell.exe              (Launch4j GUI wrapper, needs a system JRE 17+)
mvn clean javafx:run             →  run from sources via javafx-maven-plugin
powershell -File scripts/package.ps1  →  target/dist/EAShell/EAShell.exe (self-contained app-image, no JRE needed)
```

Key `pom.xml` facts:

- `maven.compiler.release = 17`; `javafx.version = 17.0.2`.
- **Not** modular — there is no `module-info.java`. JavaFX is put on the classpath, and Launch4j
  additionally passes `--module-path libs --add-modules javafx.controls,javafx.fxml,javafx.graphics`
  to the JRE. The app therefore relies on the *unnamed module* path working, which is why
  `javafx-graphics`/`javafx-base` are declared explicitly rather than pulled transitively only.
- The JAR manifest, Launch4j, and jpackage all point at **`com.eashell.Launcher`**, not `App`, as the
  main class. `Launcher` is a plain `main()` that just calls `App.main(args)` — a class extending
  `Application` run off the classpath (rather than the module path) makes the JVM refuse to start
  with "JavaFX runtime components are missing". `App` itself is unchanged and still the real entry
  point for `mvn javafx:run`.
- `maven-antrun-plugin` copies the built app JAR into `target/libs` at the `package` phase, so
  jpackage's `--input` can point at one directory containing everything (`docs/PACKAGING.md` §2).
  `copy-dependencies` is scoped to `<includeScope>runtime</includeScope>` (v2.0.1, item 29) - without
  it, the JUnit test stack was shipping inside the app-image too.
- `<version>` is the **only** place the version is written (v2.2.0, item 17): Launch4j's
  `versionInfo` uses `${project.version}`, the About tab reads the Maven-filtered
  `eashell.properties`, `package.ps1` reads the pom, and the release workflow checks the tag
  against it.
- `dependency-reduced-pom.xml` in the repo root is a leftover from a `maven-shade-plugin` setup that
  no longer exists in `pom.xml`. It is stale and unused.
- `.mvn/jvm.config` and `.mvn/maven.config` exist but are empty.

Entry points: `com.eashell.App` (declared in the javafx-maven-plugin config, for `mvn javafx:run`) and
`com.eashell.Launcher` (declared in the JAR manifest, Launch4j, and jpackage).

---

## 3. Package map

```
com.eashell
├── App.java .......................... JavaFX Application; checks SingleInstanceLock, loads
│                                        /app.png icon, hands off to MainWindow
├── Launcher.java ..................... Packaging-only entry point; does NOT extend Application
├── model/
│   ├── ScriptEntry.java .............. Data record: id (UUID), name, group (nullable), workingDir,
│   │                                   List<String> commands, env (nullable), transient
│   │                                   linkedSource. equals/hashCode are ID-ONLY.
│   ├── ProjectFile.java .............. Parses a linked project's eashell.json → LinkedProject
│   │                                   (group, read-only ScriptEntries with derived ids, problems)
│   ├── ScriptRepository.java ......... In-memory List + Gson read/write of eashell_data.json,
│   │                                   atomic save, corrupt-file recovery, legacy-path migration
│   ├── AppSettings.java .............. Preferences (theme, console font, wrap, confirm-delete) +
│   │                                   remembered window geometry; normalize() sanitizes on load
│   ├── SettingsRepository.java ....... Gson read/write of settings.json; unreadable → defaults
│   └── GroupNotesRepository.java ..... Notes for the user's own groups ⇄ group_notes.json
├── service/
│   ├── ProcessRunner.java ............ Runnable. Executes a ScriptEntry's commands sequentially and
│   │                                   reports output and progress into a ScriptRun; sendInput(), stop()
│   ├── ProcessStopper.java ........... Stops a command: asks it with Ctrl+C, then by force
│   ├── ScriptRun.java ................ The latest run of one script: state, steps (one per command),
│   │                                   output. No widgets; touched on the FX thread only
│   ├── RunState.java ................. IDLE, WAITING, RUNNING, STOPPING, SUCCEEDED, FAILED, STOPPED
│   ├── ConsoleBuffer.java ............ Output text → lines: \r, tabs, limits
│   ├── ConsoleLine.java .............. One line and what it is (output, typed answer, error, warning)
│   └── ProjectFileWatcher.java ....... WatchService on linked files' folders → onChange(file)
├── ui/
│   ├── MainWindow.java ............... Composition root, all user-action handlers, runs by script id
│   ├── components/
│   │   ├── ScriptListPanel.java ...... Left: search + Add, groups of rows, "N running", settings, help
│   │   ├── ScriptRow.java ............ One script in the list: mark, name, commands or result, ▷ / □
│   │   ├── StateMark.java ............ The state as a shape (pearl, ring, check, cross, square)
│   │   ├── NoteBadge.java ............ The small page beside a group's name: tooltip = note, click = edit
│   │   ├── ScriptPanel.java .......... Right: the selected script - title, actions, note, steps, output,
│   │   │                              answer field; or the welcome text
│   │   ├── CommandSteps.java ......... The commands as a row of chambers: done, running, failed, to come
│   │   ├── ConsoleView.java .......... The output: virtualized, selectable, links, keeps the reading place
│   │   ├── ShellImprint.java ......... The shell's outline where there is nothing to read yet
│   │   └── Icons.java ................ SVG icons, colored by CSS
│   └── dialogs/
│       ├── Dialogs.java .............. setUp() for every dialog + message() / confirm()
│       ├── DialogButtons.java ........ Translated buttons
│       ├── ScriptDialog.java ......... Add/edit form; the button is off until the form is valid
│       ├── NoteDialog.java ........... Edit one note (script or group); blank = remove
│       ├── SettingsDialog.java ....... Edits AppSettings; pushes live previews through a callback
│       └── HelpDialog.java ........... Tabs: Getting started / Shortcuts / Tips & limits / About
└── util/
    ├── AppPaths.java ................. Chooses the data folder (override, portable, per user)
    ├── Constants.java ................ File paths, buffer/timeout numbers, sizes
    ├── RunText.java .................. A run's state and duration in words
    ├── StyleManager.java ............. The shared app/theme stylesheet list every scene and dialog
    │                                  binds to — colors live in CSS, not here
    ├── Theme.java .................... Built-in themes → palette stylesheet under styles/themes/
    ├── AppInfo.java .................. Version, read from Maven-filtered /eashell.properties
    ├── HelpContent.java .............. Which sections/shortcuts HelpDialog shows (text: help.* keys)
    ├── I18n.java ..................... t(key[, args]) over i18n/messages*.properties (UTF-8)
    ├── Language.java ................. Supported UI languages (code + native name)
    ├── SingleInstanceLock.java ....... FileChannel.tryLock() on a lock file under the data dir
    ├── UI.md .......................... (UA) Widget tree as it was before v2.5.0 — historical
    └── style_guide/ ................... (UA) Palette / styling notes — pre-CSS-migration, historical
```

`src/main/resources/` holds `app.ico` (Launch4j), `app.png` (window icon), `demo.png` (README),
`styles/app.css` (the application stylesheet and default palette — see §7), `styles/themes/*.css`
(palette-only overrides, one per non-default theme), `i18n/messages*.properties` (UI text, one file
per language — §7a) and `eashell.properties` (the only
Maven-filtered resource: `version=${project.version}`).

---

## 4. Dependency direction

```mermaid
graph TD
    App --> MainWindow
    App --> SingleInstanceLock
    MainWindow --> ScriptRepository
    MainWindow --> ProcessRunner
    MainWindow --> ScriptRun
    MainWindow --> ScriptListPanel
    MainWindow --> ScriptPanel
    MainWindow --> dialogs[Dialogs, ScriptDialog, SettingsDialog, ...]
    ScriptListPanel --> ScriptRow
    ScriptListPanel --> NoteBadge
    ScriptRow --> StateMark
    ScriptPanel --> CommandSteps
    ScriptPanel --> ConsoleView
    ScriptRow --> ScriptRun
    ScriptPanel --> ScriptRun
    ProcessRunner --> ScriptRun
    ScriptRun --> ConsoleBuffer
    ScriptRepository --> ScriptEntry
    ProcessRunner --> ScriptEntry
```

Two properties are worth calling out because they constrain every future change:

1. **`MainWindow` is the only mediator.** Child components never talk to each other or to the
   repository; `ScriptListPanel` and `ScriptPanel` each get an `Actions` interface that `MainWindow`
   implements. All coordination logic is in one class, on purpose.
2. **`ScriptRun` is the boundary between processes and widgets** (v2.5.0). `ProcessRunner` knows no
   widget: it reports into a `ScriptRun`, and the UI reads from it. It still uses
   `Platform.runLater` for the hop, so its tests start the JavaFX toolkit, but they need no window.

---

## 5. Runtime & threading model

| Thread | Created by | Purpose |
| --- | --- | --- |
| JavaFX Application Thread | JavaFX | All widgets and every `ScriptRun`. Every cross-thread update funnels through `Platform.runLater`. |
| Runner threads | `Executors.newFixedThreadPool(8)` in `MainWindow` (daemon) | One per running script; executes `ProcessRunner.run()` — the sequential command loop, blocking on `process.waitFor()`. Bounded so running a whole group can't spawn unlimited threads and processes at once; the rest wait (`RunState.WAITING`). |
| Reader threads | `ProcessRunner.execute` (daemon) | One per *command*; drains that process's merged stdout+stderr stream. |
| Stop threads | `ProcessRunner.stop()` (**not** daemon) | One per `stop()` call. Every caller is on the FX thread, and a program gets up to `SOFT_STOP_TIMEOUT_SECONDS` to close by itself (`ProcessStopper`). Not a daemon, so that after the window is closed the JVM waits for it: the processes have to be gone first. |
| Project watcher | `ProjectFileWatcher` (daemon) | Waits for changes of linked `eashell.json` files (§7b). |

State:

- `MainWindow.runs : Map<String, ScriptRun>` — keyed by **script id** (`ScriptEntry.getId()`), not
  name; FX thread only. It holds each script's *latest* run, finished ones included, so their output
  stays readable. `ScriptRun.isActive()` (waiting, running or stopping) is the source of truth for
  "is this script running".
- `ScriptRun` keeps the state, one step per command (when it started and ended, its exit code or why
  it could not start) and the `ConsoleBuffer`. Each change raises `revisionProperty()`.
- Each report carries its `ProcessRunner`; a `ScriptRun` ignores reports from any but the current
  one. A script stopped while waiting still gets its turn in the pool later, and may have been
  started again by then.
- `ProcessRunner.running : volatile boolean` — the cooperative cancellation flag.

### Output

Raw process output is never pushed straight to the UI. The reader thread appends it to
`ProcessRunner.pending` (at most `MAX_PENDING_OUTPUT` characters), and the first character schedules
a hand-over `UI_UPDATE_INTERVAL_MS` later. Scheduling on the first character, not on the next chunk,
is what makes a prompt without a newline appear. Before "command finished" is reported, whatever is
still pending is handed over first, so the last lines never get lost or arrive late.

`ConsoleBuffer` turns the text into lines: `\r` rewrites the current line, tabs become spaces, a
very long line is split, and only the last `MAX_CONSOLE_LINES` lines are kept. `ConsoleView` shows
them in a `ListView`, so the cost of a flood doesn't depend on how much there is. While the last
line is visible it follows the output; once you scroll up it holds the place, even when old lines
fall out of a full buffer, until you return to the end.

### Sequence — running a script

```mermaid
sequenceDiagram
    actor U as User
    participant UI as ScriptRow / ScriptPanel
    participant MW as MainWindow
    participant SR as ScriptRun
    participant EX as ExecutorService
    participant PR as ProcessRunner
    participant OS as OS process

    U->>UI: ▷ / F5 / double-click
    UI->>MW: toggle(entry)
    MW->>SR: prepare(entry)   %% WAITING; the old output is cleared
    MW->>EX: submit(runner)
    Note over EX,PR: may have to wait - the pool is bounded to 8
    EX->>PR: run()
    loop for each command
        PR->>SR: stepStarted   %% RUNNING
        PR->>OS: ProcessBuilder.start()
        OS-->>PR: output (reader thread)
        PR->>SR: output, at most every 50 ms
        OS-->>PR: exit code
        PR->>SR: stepFinished(exit code)
    end
    PR->>SR: finish(SUCCEEDED / FAILED / STOPPED)
    SR-->>UI: revisionProperty changes → repaint
```

A command that exits with a code other than 0 makes the run `FAILED`, but the commands after it still
run, as before v2.5.0. One that can't be started at all (the folder is gone) ends the run.

### Sequence — stopping

```mermaid
sequenceDiagram
    participant Trigger as Stop / Restart / Delete / Stop all / window close (FX thread)
    participant PR as ProcessRunner.stop()
    participant ST as stop thread
    participant P as The shell
    participant D as Its descendants

    Trigger->>PR: stop()
    PR->>PR: running = false
    PR->>ST: start ProcessStopper.stop(process)
    PR-->>Trigger: returns immediately
    ST->>D: Ctrl+C through a helper process (SIGTERM outside Windows)
    Note over ST,D: up to 5 s to save their data
    ST->>P: destroy()
    ST->>D: destroy()
    ST->>P: waitFor(2 s), else destroyForcibly()
    loop until nobody new is found
        ST->>D: descendants that appeared meanwhile: destroy()
    end
    ST->>D: whoever is still alive: destroyForcibly()
    ST-->>PR: the run is finished only now
```

Asking first is skipped when nobody could hear it, and cut short when the shell goes on to another
program; the reasons are in `ProcessStopper` and item 40. After the window is closed the JVM, and with
it the single-instance lock, stays for as long as the programs need, 5 s at most.

Two more details are deliberate ([`IMPROVEMENTS.md`](IMPROVEMENTS.md) item 39). The shell goes **first**:
with its child killed first, a shell carries on with the next program of the line. And the
descendants are listed **again** once the shell is dead: listing takes a while, and the shell may
have started one more program in between.

**Restart** is a stop, and a start from `MainWindow` once the run has ended; only then is the dev
server's port free again. **Delete** of a running script stops it first. **Closing the window** stops
everything.

---

## 6. Data model & persistence

`eashell_data.json` — a JSON array, pretty-printed by Gson, written to **`%USERPROFILE%\.eashell\`**
(`Constants.DATA_FILE`), independent of the launch directory. An existing CWD-relative file
(`Constants.LEGACY_DATA_FILE`) is *copied* (not moved) to the new location on first run.

The directory is chosen once at startup by `util/AppPaths` (v2.1.0), in this order:
`-Deashell.data.dir=<path>` override → **portable mode** (a `portable.txt` next to `EAShell.exe`,
or next to the JAR for `java -jar`, and that folder is writable) → `<app dir>\data\` → otherwise
`%USERPROFILE%\.eashell\`. The lock file follows the data dir, so each portable copy has its own
single-instance lock. Legacy CWD migration is disabled in portable mode, so a portable copy never
adopts a stray file from wherever it was launched.

```json
[
  {
    "id": "6f1e2b2a-...-uuid",
    "name": "API server",
    "group": "Shop App",
    "workingDir": "C:\\Projects\\shop-app\\server",
    "commands": ["npm run dev"]
  }
]
```

Repository semantics (`ScriptRepository.java`):

- Loaded once in the constructor; the in-memory `List` is the working copy. The constructor also
  accepts an explicit `(dataFile, legacyDataFile)` pair (package-private) so tests can point it at a
  `@TempDir` instead of the real per-user location.
- `getAll()` returns a **defensive copy of the list** — but the `ScriptEntry` objects inside are
  shared and mutable.
- `add` / `update` / `remove` each call `save()`, which writes UTF-8 to a `.tmp` file and atomically
  renames it over the real one (`Files.move(..., REPLACE_EXISTING, ATOMIC_MOVE)`) — a crash or full
  disk mid-write can no longer leave a truncated, unparseable file behind.
- `update` locates the old entry via `List.indexOf` → uses `ScriptEntry.equals` → **matches by id**.
  Renaming, regrouping, or editing anything else about a script preserves its identity as long as the
  caller carries the id forward (see `CLAUDE.md` rule 2).
- `loadEntries` catches both `IOException` and `JsonSyntaxException`. On the latter, the corrupt file
  is renamed to `eashell_data.json.corrupt-<timestamp>`, the in-memory list resets to empty, and
  `wasDataFileCorrupt()`/`getCorruptDataFileBackupPath()` let `MainWindow` show an explanatory message
  — the window still appears, nothing is silently discarded.
- Entries loaded without an `id` (data saved before ids existed) are backfilled with a fresh UUID and
  immediately persisted, so identity doesn't drift across relaunches.

Because `id` — not `name` — is the identity used by `equals`, by the list's rows, and by
`MainWindow.runs`, **duplicate script names are fine**; groups make that a normal occurrence.

---

## 7. UI layer & styling system

A `SplitPane`: `ScriptListPanel` on the left, `ScriptPanel` on the right. The list is the navigation;
the right side always shows the selected script. The list keeps its width when the window is resized.
Window default 1400×800, at least 760×480. Each component's doc comment draws its widget tree
([`UI.md`](../src/main/java/com/eashell/util/UI.md) shows the window before v2.5.0).

**What the look means.** Mother-of-pearl marks only what is alive: the running command, its mark in
the list, and the button that starts one. Coral marks only failure and deletion. Each state also has
its own *shape* (`StateMark`), so none depends on color. The light moving over the running command is
drawn at `SHIMMER_FPS`, stops while the window is minimized, and can be turned off in Settings.

Styling is a real stylesheet: **`src/main/resources/styles/app.css`**. Colors are custom properties
on `.root` (e.g. `-fail`; the roles are listed at the top of the file), referenced by every rule that needs them — a color exists in
exactly one place, and since v2.2.0 no rule contains a color literal (shadows are properties too, with their
alpha baked in). The theme pictures in Settings are the exception: each has to show its own palette.

**Themes (v2.2.0).** The `.root` block in `app.css` *is* the default Amethyst palette.
Each other `Theme` enum value points at `styles/themes/<name>.css`, which contains only a `.root`
block redefining those properties. `StyleManager` owns one `ObservableList<String>` —
`[app.css]` or `[app.css, theme.css]` — and every scene / `DialogPane` binds its own stylesheet list
to it with `StyleManager.attachStylesheets(...)` (`Bindings.bindContent`). `StyleManager.setTheme()`
swaps that list, so the main window *and any dialog open at that moment* restyle at once — which is
how the Settings dialog previews a theme live. Adding a theme = one CSS file + one enum constant;
adding a rule = take every color from a property, or it won't follow the theme.

Console font size can't be a CSS variable (JavaFX looked-up values are colors only), so
`MainWindow` puts a `console-font-<n>` class on the scene root and `app.css` has one
`.console-font-<n>` rule per size in `Constants.CONSOLE_FONT_SIZES` — a test checks
the two stay in sync. Components apply a look with
`node.getStyleClass().add("some-class")`; hover and focus states are real `:hover`/`:focused` CSS
rules, which only override the specific properties they declare (unlike the old JS-based
`setOnMouseEntered`/`Exited` approach, which replaced the entire inline style string and could
silently wipe any other style set on the node).

**Dialogs own their own `Scene`** and do not inherit the main window's stylesheet automatically, so
each one goes through `Dialogs.setUp(...)`: it attaches the shared stylesheet list and styles the
buttons. `Dialogs.message(...)` and `Dialogs.confirm(...)` replace JavaFX's `Alert`.

Design intent and the *original* palette rationale are documented in
[`../src/main/java/com/eashell/util/style_guide/`](../src/main/java/com/eashell/util/style_guide/) —
useful for the "why this color" story, not for how styling is wired today.

### 7a. Interface language (v2.2.0)

Every user-visible string is a key in `src/main/resources/i18n/messages.properties` (English, the
base bundle) with a translation per language in `messages_<code>.properties` (`_uk` today).
`I18n.t("key")` returns the text; `I18n.t("key", args...)` runs it through `MessageFormat`.
The brand (`EA Shell`) stays in `Constants`.

- **Loaded with `ResourceBundle.Control.getNoFallbackControl`.** English *is* the base bundle (there
  is no `messages_en`), so the default control would fall back to the JVM locale's bundle first —
  English would silently come out Ukrainian on a Ukrainian Windows. A key missing from a
  translation still falls back to English through the parent chain.
- **Chosen once per session.** `App.start` reads `language` from `settings.json`, calls
  `I18n.setLanguage` and `Locale.setDefault` (so JavaFX's own text such as context menus follows),
  all before the single-instance check so even that warning is translated. Settings only stores the
  new choice and asks for a restart: rebuilding every widget live, consoles of running scripts
  included, isn't worth it for a once-ever setting.
- **Dialog buttons** come from `DialogButtons`, not `ButtonType.OK/CANCEL/CLOSE` — the built-in
  ones are translated by JavaFX's own bundles, which have no Ukrainian.
- **`I18nTest`** fails the build if any language file is missing a base key, has an extra one, or
  has different `{n}` placeholders, and if an unescaped `'` would make `MessageFormat` eat text.
- **Adding a language:** copy `messages.properties` to `messages_<code>.properties`, translate the
  values, add one constant to `Language`. No other code changes.

### 7b. Linked projects — `eashell.json` (v2.3.0)

A project folder can be *linked*: its `eashell.json` (format: [`AI_AGENTS.md`](AI_AGENTS.md),
schema: [`eashell.schema.json`](eashell.schema.json)) is shown as a separate, read-only group that
reloads whenever the file changes. The intended writer is an AI agent working on that project.

- **Storage.** `settings.json` → `linkedProjects` (absolute file paths). Linked scripts are never
  added to `ScriptRepository`; `ScriptEntry.linkedSource` is `transient`, so they can't leak into
  `eashell_data.json` either.
- **Identity.** `ProjectFile.idFor(file, name)` = name-based UUID of (lower-cased path, name), so a
  reload yields the same ids and a running linked script stays attached to its row (rule 2).
- **Live reload.** `ProjectFileWatcher` (own daemon thread, no JavaFX) watches each linked file's
  folder for CREATE/MODIFY/DELETE — CREATE matters because many writers save via temp-file +
  rename. `MainWindow.onProjectFileChanged` hops to the FX thread and debounces per file
  (`PROJECT_RELOAD_DEBOUNCE_MS`), then `reloadProject` re-parses and calls `refreshScriptList()`.
- **Failure handling.** One bad script entry → skipped, listed as a problem above the group. An
  unreadable / non-JSON file (`fatal`) → the previous good scripts stay with the error shown.
- **Safety.** Linking is an explicit user action (Add → Link a project / Ctrl+L); nothing is linked
  or run automatically. Linked scripts can be run but not edited.
- `ScriptListPanel` remembers collapsed groups for the session, since live reloads rebuild the
  list often (still not persisted across restarts — §9).

### 7c. Notes (v2.4.0)

A note is free text. A script's note stands above its output; a group's is behind a `NoteBadge`, the
small page beside its name (tooltip on hover, editor on click). Without a note the badge is invisible
until the group header is hovered (`.note-empty` in `app.css`).

- **Script notes:** `ScriptEntry.note`, saved in `eashell_data.json` with the script; editable from
  the script's menu (via `ScriptEntry.copy()` to keep the id) or the edit dialog.
- **User group notes:** `group_notes.json`, `Map<groupName, note>` (Ungrouped = key `""`), in
  `GroupNotesRepository`. A separate file because a group has no object of its own and
  `eashell_data.json` is a bare array older versions must still read.
- **Linked projects:** top-level `note` and per-script `note` in `eashell.json`; read-only, and
  nothing is shown without one.
- `ScriptListPanel` now groups by the stored group key (not the translated "Ungrouped" label), so
  notes and collapse state are language-independent.

---

## 8. Cross-platform command execution

`ProcessRunner.run()` branches on `os.name`:

| Platform | Invocation |
| --- | --- |
| Windows | `powershell.exe -NoProfile -ExecutionPolicy Bypass -Command` with a fixed script that sets UTF-8 and runs the command from the `EASHELL_COMMAND` variable (item 34) |
| Other | `sh -c <cmd>` |

`pb.redirectErrorStream(true)` merges stderr into stdout, so the output is one interleaved
stream. `ConsoleLine` colors a line that *looks* like an error or a warning; which stream it came
from isn't known ([`ROADMAP.md`](ROADMAP.md) §5.4).

Implications to keep in mind:

- **The exit code decides success.** PowerShell itself would report 0 or 1 at best, so
  `EXIT_WITH_CODE` follows the user's command inside the script block, on a line of its own, where
  `$?` still describes that command. With `2>&1` Windows PowerShell 5.1 turns `$?` false for anything
  a program writes to stderr; that case is recognized and isn't a failure (item 35).
- `-ExecutionPolicy Bypass` is intentional (the app exists to run arbitrary user commands) but means
  EAShell will happily execute anything in `eashell_data.json`. That file is user-owned and
  git-ignored; treat it as trusted input only.
- The process stream is decoded as **UTF-8** (`Constants.CONSOLE_CHARSET`), matching the
  `OutputEncoding` forced on the PowerShell side — Cyrillic/box-drawing output that used to mojibake
  now round-trips correctly.
- `pb.environment().put("NO_COLOR", "1")` / `"TERM", "dumb"` are set before every command, so
  well-behaved CLI tools don't emit ANSI escapes in the first place.
- **stdin now works.** `ProcessRunner` opens a `BufferedWriter` on the process's output stream per
  command and exposes `sendInput(line)`, wired to the answer field under the output.
  Not every program reads stdin (full-screen TUIs, `pause`), and PowerShell's `-Command` invocation
  can swallow the pipe in some cases — see [`ROADMAP.md`](ROADMAP.md) §2 for the known limitations.
- The working directory is passed to `ProcessBuilder.directory(new File(...))` without an existence
  check; a missing directory surfaces as an `IOException`: the step says it could not start, with the
  reason in the output.
  (`ScriptDialog` does check `Files.isDirectory(...)` before letting you save a *new* entry, but an
  existing entry's directory could still disappear later.)

---

## 9. Known behavioural gaps

These are architectural facts, not style opinions — they change how the app behaves. Fixes and
priorities are in [`IMPROVEMENTS.md`](IMPROVEMENTS.md); this list only covers what's still open as of
v2.5.0.

1. **Cleanup only runs from the window's close button**, not from `Platform.exit()` or an OS-level
   shutdown — item 13.
2. **A few programs exit with a code other than 0 on success** (`robocopy`) and are shown as failed.
   The user can append `; exit 0`.
3. **Collapsed groups aren't remembered across restarts**, only for the session
   ([`ROADMAP.md`](ROADMAP.md) §6).
4. **Starting a script with the triangle in its row doesn't select it**, so the right side keeps
   showing the script you were looking at.

---

## 10. Where to extend

Concrete designs for planned features — and the list of things deliberately not being built — are in
[`ROADMAP.md`](ROADMAP.md). The table below is the general map.

| You want to… | Touch |
| --- | --- |
| Add a field to a script (env vars, shell choice, autostart) | `ScriptEntry` → `ScriptDialog` form + `extractScriptEntry` → `ScriptPanel` render → `ProcessRunner` use. JSON is additive-safe: unknown/missing fields deserialise to `null`, as `group` and (historically) `id` already demonstrate. |
| Change how commands run | `ProcessRunner.execute()` only. Keep the `running` checks in `run()` and after `pb.start()`. |
| Add an action | A method in `ScriptListPanel.Actions` or `ScriptPanel.Actions`, implemented in `MainWindow`; its key in `MainWindow`, its line in `HelpContent`. |
| Change the list (sorting, another filter) | `ScriptListPanel.rebuild()` is the single render path, used after every mutation; a run's progress only updates its row. |
| Change persistence (multiple profiles, SQLite) | `ScriptRepository` is fully encapsulated — `MainWindow` only calls `getAll/add/update/remove`. The `(dataFile, legacyDataFile)` constructor already demonstrates injecting a different location. |
| Restyle | `src/main/resources/styles/app.css` only. Add a custom property to `.root` for a new color, a class for a new look. |

---

## 11. Testing status

74 tests, run by `mvn test`, `package.ps1` and CI:

- `model/` — identity, JSON round-trips, files from older versions, missing and corrupt files,
  `eashell.json` parsing. Repositories take explicit file paths, so tests use `@TempDir`.
- `ConsoleBufferTest` — lines, `\r`, CRLF split between chunks, tabs, limits.
- `ScriptRunTest` — real commands through `ProcessRunner`: exit codes, `2>&1`, a prompt without a
  newline, answers, stopping without leftovers. It starts the JavaFX toolkit and is skipped where
  there is none.
- `SoftStopTest` — a real program saves its data on Ctrl+C, or is killed when it takes too long. Windows only.
- `I18nTest`, `AppPathsTest`, `ProjectFileWatcherTest`.

Not covered: the widgets. After changing them, run the app against invented data
(`-Deashell.data.dir=<temp dir>`) and check by hand.
