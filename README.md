# EAShell

![Loading Demo](src/main/resources/app.ico)

<div align="center">

**A modern JavaFX application for managing and executing CLI commands from a single interface**

[![Java](https://img.shields.io/badge/Java-17+-orange.svg)](https://www.oracle.com/java/)
[![JavaFX](https://img.shields.io/badge/JavaFX-17.0.2-blue.svg)](https://openjfx.io/)
[![Maven](https://img.shields.io/badge/Maven-3.8+-red.svg)](https://maven.apache.org/)
[![License](https://img.shields.io/badge/License-GPL-green.svg)](LICENSE)

</div>

---

## 📋 Overview

EAShell is a lightweight desktop application designed to simplify working with command-line scripts and programs. Instead of juggling multiple terminal windows, you can organize, manage, and execute all your CLI commands from one elegant interface.

### ✨ Key Features

- **🚀 Quick Script Execution** - Run multiple commands with a single click
- **📁 Working Directory Support** - Execute scripts in specific folders
- **🗂️ Script Groups** - Organize scripts into collapsible groups, with a one-click "run the whole group" action
- **↕️ Your order** - Drag scripts to another place or into another group
- **🔎 Search** - Filter by name, group or command (Ctrl+F), or show only what is running
- **⌨️ Interactive Input** - Answer a running process's prompts (e.g. `Read-Host`) from a field under the output
- **📟 Real-time Output** - Every script keeps the output of its latest run: errors in red, clickable links, progress bars (`\r`) shown as one updating line. Scroll up and it stays where you are reading
- **🚦 Honest results** - A command that exits with a code other than 0 is shown as failed, with the code, in the list and above the output
- **🔁 Run, restart, stop** - Restart waits until the old processes are really gone; stopping a script, or closing the window, lets its programs save their data first (like Ctrl+C) and ends everything the script started
- **💾 Persistent, Crash-Safe Storage** - Scripts are saved under your user profile (`%USERPROFILE%\.eashell\`), written atomically, and recovered gracefully if the file ever gets corrupted
- **🎨 Modern UI with themes** - Five built-in themes (Amethyst - the default, Midnight, Graphite, Emerald, and the light Daylight), previewed live in Settings
- **🌐 English and Ukrainian interface** - Pick the language in Settings; adding another is one translation file
- **⚙️ Settings** - Language, theme, console font size, line wrapping, delete confirmation, animation, and remembered window size and position
- **🔗 Linked projects for AI agents** - Link a project folder and its `eashell.json` shows up as a live-reloading group: an AI agent (or you) writes the project's run/test/seed commands there and they appear instantly - see [docs/AI_AGENTS.md](docs/AI_AGENTS.md)
- **📝 Notes** - Write down what a script is for or in which order to start a group. A script's note is shown above its output, a group's note when you point at the small page next to its name
- **❔ Built-in help** - Getting started, keyboard shortcuts, known limits, and an About tab showing the version and data folder (F1)
- **⚡ Multi-threaded** - Run multiple scripts simultaneously (up to 8 at once, the rest wait their turn)
- **📦 Standalone Windows build** - `scripts/package.ps1` produces a self-contained `.exe` that needs no Java installed
- **🖥️ Cross-platform** - Works on Windows, Linux, and macOS

---

## 🖼️ Screenshots

![Demo](src/main/resources/demo.png)

The list on the left is the navigation: it shows every script and how its latest run went. The
right side is the selected script: its commands as a strip (done, running, failed, still to come),
its output, and a field to answer the program while it runs.

---

## 🚀 Getting Started

### Prerequisites

- **Java 17 or higher** installed on your system
- **Maven 3.8+** (for building from source)

### Installation

#### Option 1: Standalone build (Windows, no Java required)

**Nothing needs to be installed first** - no Java, no Maven. On a fresh clone:

- **`run.cmd`** - double-click. The first time it builds the app (a few minutes), then starts
  `dist\EAShell\EAShell.exe`; later runs start it straight away.
- **`build-portable.cmd`** - rebuild after pulling new code.

If no JDK 17+ or Maven is found (`JAVA_HOME`, `PATH`, `C:\Program Files\...`), the build downloads
Eclipse Temurin 17 and Apache Maven into the repo's `.tools\` folder, verifying their checksums - no
installer, no admin rights, nothing changed system-wide. Offline: put a JDK 17+ `.zip` into
`.tools\` first. The first build needs internet for Maven dependencies either way.

Output, in `dist\` (outside `target\`, so `mvn clean` doesn't touch it):

- `dist\EAShell\` - the app itself, with its own trimmed Java runtime. Rebuilding replaces the
  app but keeps `dist\EAShell\data\` (your scripts).
- `dist\EAShell-<version>-portable.zip` (~32 MB) - **to use on another PC, copy just this**,
  unzip anywhere (a USB stick works) and run `EAShell\EAShell.exe`. No Java needed there.

> `target\EAShell.exe` from a plain `mvn package` is a different thing: a Launch4j wrapper that
> **does** need Java 17+ installed. For another PC, use the ZIP above.

**Portable mode:** the zipped folder contains a `portable.txt` next to `EAShell.exe`, which makes
the app keep its scripts in `EAShell\data\` instead of `%USERPROFILE%\.eashell` - the folder is
fully self-contained and the window title shows *(portable)*. Delete `portable.txt` to switch to
per-user storage (also what happens automatically if the folder isn't writable, e.g. under
`C:\Program Files`). Build with `-NoPortable` to omit it. See
[`docs/PACKAGING.md`](docs/PACKAGING.md) for details, including the (not yet built) MSI installer path.

#### Option 2: Build from Source

```bash
# Clone the repository
git clone https://github.com/SamuiRo/EAShell.git
cd EAShell

# Build with Maven
mvn clean package

# Run the application (<version> = the <version> in pom.xml, e.g. 2.2.0)
java -jar target/EAShell-<version>.jar
```

#### Option 3: Run with Maven

```bash
mvn clean javafx:run
```

---

## 📖 Usage

### Creating a Script

1. Press **Add → New script** (Ctrl+N)
2. Fill in the script details:
    - **Name**: a descriptive name for your script
    - **Folder**: where the commands run
    - **Commands**: one or more CLI commands, one per line. They run in order, each line in a fresh
      shell
    - **Group** *(optional)*: pick an existing group or type a new one
    - **Note** *(optional)*: shown above the script's output
3. Press **Add script**. While something is missing the button is off, and the line above it says
   what

### Running a Script

Press the triangle in the list, double-click the script, or select it and press **F5**. Select a
script to see its output. The mark in front of its name tells how the latest run went:

| Mark | Meaning |
| --- | --- |
| lit pearl | running |
| ring | waiting for its turn (8 run at once), or stopping |
| check | every command exited with 0 |
| cross | a command failed: it exited with another code, or could not start. The commands after it still run |
| square | you stopped it |

- **Stop** asks the program to close, the way Ctrl+C does in a terminal, so a server or a database
  can save its data. What still runs after 5 seconds is ended, with everything the script started.
  **Stop all** is at the bottom of the list while something runs
- **Restart** (the round arrow, or F5 while it runs) stops, waits and starts again
- **Run a whole group**: the triangle next to the group's name
- **Answer a prompt**: type into the field under the output and press Enter
- **Closing the window stops everything that is running**

> Some programs exit with a code other than 0 even when all went well - `robocopy`, for one. They
> are shown as failed; append `; exit 0` to such a command if that bothers you.

### Managing Scripts

**Edit**, **Edit note**, **Open folder** and **Delete** are in the three-dot menu next to the
script's name and in the right-click menu in the list. Deleting a running script stops it first.

**Drag** a script to another place or into another group, or move it within its group with Alt+↑ and
Alt+↓. Groups are sorted by name; linked projects keep the order of their `eashell.json`. While the
list is filtered the order can't be changed.

### Linking a project (eashell.json)

Press **Add → Link a project** (Ctrl+L) and pick a project folder. Its `eashell.json` becomes a
group of its own that updates the moment the file changes - ideal when an AI agent is building the
project and keeps the commands (backend, frontend, seed, tests) up to date for you. Linked scripts
are read-only in EAShell and never start by themselves. To unlink, use the three dots next to the
group's name; the file stays. Format, JSON schema and a ready-to-paste note for your project's
`CLAUDE.md`/`AGENTS.md`: **[docs/AI_AGENTS.md](docs/AI_AGENTS.md)**.

### Notes

A script's note is shown above its output; write it in **Edit** or **Edit note**. A group's note is
behind the small page next to its name: point at it to read, click to edit. A group without one
shows the page only while you point at the group. Linked projects take their notes from
`eashell.json` (`"note"` on the file or on a script).

### Keyboard

| Key | Action |
| --- | --- |
| F5 / Shift+F5 | run (or restart) / stop the selected script |
| Ctrl+F | find a script; Esc clears, ↓ goes to the list |
| ↑ ↓, Enter | in the list: select, run or stop |
| Alt+↑ ↓ | in the list: move the script within its group |
| F2, Delete | in the list: edit, delete |
| Ctrl+N, Ctrl+L | new script, link a project |
| Ctrl+, / F1 | settings / help |

### Transferring Scripts

Scripts are stored in `eashell_data.json` under `%USERPROFILE%\.eashell\` (not the application
directory - this is independent of where you launch EAShell from). To transfer your scripts:

1. Locate `%USERPROFILE%\.eashell\eashell_data.json`
2. Copy it to your new installation's `%USERPROFILE%\.eashell\` folder
3. Replace the existing file (or merge manually if needed)

---

## 🏗️ Project Structure

```
eashell/
├── src/main/java/com/eashell/
│   ├── App.java                    # Application entry point (checks the single-instance lock)
│   ├── Launcher.java               # Packaging-only entry point (jpackage/java -jar)
│   ├── model/                      # Scripts, linked projects, settings, notes + their JSON files
│   ├── service/
│   │   ├── ProcessRunner.java      # Runs a script's commands, incl. stdin
│   │   ├── ProcessStopper.java     # Stops them: Ctrl+C first, then by force
│   │   ├── ScriptRun.java          # The latest run of one script: state, steps, output
│   │   └── ConsoleBuffer.java      # The output as lines
│   ├── ui/
│   │   ├── MainWindow.java         # Main window; the only mediator between the parts
│   │   ├── components/             # ScriptListPanel + ScriptRow, ScriptPanel + CommandSteps, ConsoleView...
│   │   └── dialogs/                # Script, note, settings, help, messages
│   └── util/                       # Constants, translations, themes, paths, single-instance lock
├── src/main/resources/
│   ├── styles/app.css              # All colors and CSS rules; styles/themes/ = other palettes
│   └── i18n/                       # UI text, one file per language
├── scripts/package.ps1             # Builds a self-contained app-image (see docs/PACKAGING.md)
├── pom.xml                         # Maven configuration
└── %USERPROFILE%\.eashell\eashell_data.json  # Script storage (auto-generated, not in the repo)
```

The full map is in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

---

## 🔧 Configuration

### Settings (Ctrl+,)

| Setting | Default |
| --- | --- |
| Language | English (also: Українська) - applied after a restart |
| Theme | Amethyst |
| Console font size | 13 |
| Wrap long lines in the console | on |
| Ask before deleting a script | on |
| Remember window size and position | on |
| Animate the running command | on |

Theme, font size and wrapping preview live while the dialog is open; Cancel reverts them.
Preferences are stored in `settings.json` next to `eashell_data.json` (never inside it) - deleting
`settings.json` simply restores the defaults.

### Adding an interface language

1. Copy `src/main/resources/i18n/messages.properties` to `messages_<code>.properties` (e.g. `_pl`)
   and translate the values. Keep the keys and `{0}`-style placeholders unchanged.
2. Add one line to `src/main/java/com/eashell/util/Language.java`, e.g. `POLISH("pl", "Polski")`.
3. Run `mvn test` - it fails if the new file misses a key or breaks a placeholder.

### System-Specific Execution

- **Windows**: Commands are executed via PowerShell with `-NoProfile` and `-ExecutionPolicy Bypass`,
  with output forced to UTF-8 and `NO_COLOR`/`TERM=dumb` set so ANSI escapes aren't emitted
- **Linux/macOS**: Commands are executed via `sh -c`

### Performance Settings

The application includes optimized settings for output handling (see `Constants.java`, the
authoritative source for these numbers):
- UI update interval: 50ms
- Output kept: the last 5,000 lines of each script, until its next run
- Concurrent scripts: up to 8 at once (the rest wait rather than piling up threads)

---

## 🛣️ Roadmap

Planned features for future releases:

- [ ] **Script Timers** - Schedule scripts to run at specific times
- [ ] **Performance Optimizations** - Improved memory usage and responsiveness
- [ ] **Script Templates** - Pre-configured templates for common tasks
- [ ] **Export/Import** - Advanced script sharing capabilities
- [ ] **Environment Variables** - Editing them for your own scripts (linked projects already have `env`)
- [ ] **Command History** - Track execution history and outcomes

---

## 🤝 Contributing

Contributions are welcome! Here's how you can help:

1. Fork the repository
2. Create a feature branch (`git checkout -b feature/amazing-feature`)
3. Commit your changes (`git commit -m 'Add amazing feature'`)
4. Push to the branch (`git push origin feature/amazing-feature`)
5. Open a Pull Request

---

## 📝 Technical Details

### Dependencies

- **JavaFX 17.0.2** - UI framework
- **Gson 2.10.1** - JSON serialization
- **JUnit 5** - Testing framework

### Build Tools

- **Maven** - Dependency management and build automation
- **Launch4j** - Windows executable generation (requires a system JRE 17+ to run)
- **jpackage** (JDK 17+, bundled) - self-contained app-image with its own runtime, via `scripts/package.ps1`

---

## 🐛 Troubleshooting

### Application won't start
- If you're running `target/EAShell.exe` (the Launch4j build) or `java -jar ...`: ensure Java 17+ is
  installed (`java -version`) and `JAVA_HOME` is set correctly
- If you're running the standalone app-image build (`target/dist/EAShell/EAShell.exe`), it carries
  its own Java runtime and needs neither of the above
- "EAShell is already running" warning: only one instance can run at a time (by design, so two
  copies can't silently overwrite each other's data) - close the existing window first

### Scripts fail to execute
- Verify the working directory exists and is accessible
- Ensure PowerShell (Windows) or sh (Linux/macOS) is available
- Check command syntax is correct for your operating system
- Windows runs commands in Windows PowerShell 5.1: chain with `;`, not `&&`

### JSON file corruption
- The app detects invalid JSON automatically: it renames the broken file to
  `eashell_data.json.corrupt-<timestamp>` next to the real one, resets to an empty list, and shows a
  message explaining what happened - your scripts aren't silently lost, and the broken file is still
  there to inspect or recover data from by hand
- Still worth backing up `%USERPROFILE%\.eashell\eashell_data.json` regularly

---

## 📄 License

This project is licensed under the GNU GENERAL PUBLIC LICENSE - see the [LICENSE](LICENSE) file for details.

---

## 👨‍💻 Author

Created with ❤️ by the StarLith

---


---

<div align="center">

[Report Bug](https://github.com/SamuiRo/EAShell/issues) · [Request Feature](https://github.com/SamuiRo/EAShell/issues) · [Documentation](https://github.com/SamuiRo/EAShell/wiki)

</div>