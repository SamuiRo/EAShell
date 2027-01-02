package com.eashell.util;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

public class Constants {
    // Files
    public static final String DATA_FILE_NAME = "eashell_data.json";
    // Per-user (%USERPROFILE%\.eashell) by default, or <app dir>\data in portable mode -
    // never the launch directory. See AppPaths for the resolution rules.
    public static final Path DATA_DIR = AppPaths.dataDir();
    public static final Path DATA_FILE = DATA_DIR.resolve(DATA_FILE_NAME);
    // Old CWD-relative location, kept only to migrate existing users' data on first run.
    // Not used in portable mode: a portable copy must not adopt whatever file happens to sit
    // in the directory it was launched from (pointing it at DATA_FILE makes the migration a no-op).
    public static final Path LEGACY_DATA_FILE =
            AppPaths.isPortable() ? DATA_FILE : Path.of(DATA_FILE_NAME);
    public static final Path LOCK_FILE = DATA_DIR.resolve("eashell.lock");
    // UI preferences + window geometry - a separate file, never mixed into the script list.
    public static final Path SETTINGS_FILE = DATA_DIR.resolve("settings.json");
    // Notes for the user's own script groups (a group has no object of its own to hold one).
    public static final Path GROUP_NOTES_FILE = DATA_DIR.resolve("group_notes.json");

    // Buffer settings
    public static final int MAX_CONSOLE_LINES = 5000;        // per script; the oldest are dropped
    public static final int MAX_CONSOLE_LINE_LENGTH = 2000;  // longer ones are split
    public static final int CONSOLE_TAB_WIDTH = 8;
    public static final int MAX_PENDING_OUTPUT = 2_000_000;  // characters waiting for the UI
    public static final int UI_UPDATE_INTERVAL_MS = 50;
    public static final int READER_BUFFER_SIZE = 8192;

    // Process settings
    public static final boolean WINDOWS = System.getProperty("os.name").toLowerCase().contains("windows");
    public static final int SOFT_STOP_TIMEOUT_SECONDS = 5;   // for a program to save its data, then it is killed
    public static final int SOFT_STOP_POLL_MS = 50;
    public static final int PROCESS_STOP_TIMEOUT_SECONDS = 2;
    public static final int EXECUTOR_SHUTDOWN_TIMEOUT_SECONDS = 5;
    public static final Charset CONSOLE_CHARSET = StandardCharsets.UTF_8;
    // Windows: the environment variable that carries the command text to PowerShell (see
    // ProcessRunner.run - avoids Java's broken quoting of the Windows command line).
    public static final String COMMAND_ENV_VAR = "EASHELL_COMMAND";
    // Bounded so running a large group can't spawn unlimited threads/processes/tabs at once.
    public static final int MAX_CONCURRENT_SCRIPTS = 8;

    // UI dimensions
    public static final int WINDOW_WIDTH = 1400;
    public static final int WINDOW_HEIGHT = 800;
    // The list keeps its width when the window is resized - the extra room goes to the console.
    public static final double LIST_WIDTH = 348;
    public static final double LIST_MIN_WIDTH = 248;
    public static final double LIST_MAX_WIDTH = 620;
    public static final double SCROLL_STEP = 2.2; // pixels per wheel unit in the script list
    // Dragging a script: the line that shows where it lands, and scrolling at the list's edges
    public static final double DROP_LINE_HEIGHT = 2;
    public static final double DROP_LINE_INSET = 12;
    public static final double DRAG_SCROLL_ZONE = 36;
    public static final double DRAG_SCROLL_STEP = 10;
    public static final int MIN_WINDOW_WIDTH = 760;
    public static final int MIN_WINDOW_HEIGHT = 480;
    // Restored geometry smaller than this is treated as garbage and ignored. (It was also the
    // smallest window up to v2.4.0, so sizes in between come from there and are enlarged.)
    public static final int MIN_RESTORED_WIDTH = 600;
    public static final int MIN_RESTORED_HEIGHT = 400;
    public static final int MESSAGE_DIALOG_WIDTH = 420;
    public static final int SCRIPT_DIALOG_WIDTH = 560;
    public static final int SETTINGS_DIALOG_WIDTH = 560;
    public static final int HELP_DIALOG_WIDTH = 680;
    public static final int HELP_DIALOG_HEIGHT = 560;

    // Console font sizes offered in Settings. Each needs a matching .console-font-<n> rule in
    // app.css - JavaFX CSS has no variables for sizes, only for colors.
    public static final List<Integer> CONSOLE_FONT_SIZES = List.of(10, 11, 12, 13, 14, 16, 18, 20);
    public static final int DEFAULT_CONSOLE_FONT_SIZE = 13;
    public static final String CONSOLE_FONT_CLASS_PREFIX = "console-font-";

    public static final double CONSOLE_PADDING = 24;
    public static final double CONSOLE_LINE_HEIGHT = 1.37; // from line to line, in font sizes
    public static final double CONSOLE_FONT_LINE_HEIGHT = 1.17; // what Consolas has by itself

    // The script's commands, drawn as chambers (CommandSteps)
    public static final double STEP_HEIGHT = 40;
    public static final double STEP_MIN_WIDTH = 64;
    public static final double STEP_WIDTH = 190;
    public static final double STEP_MAX_WIDTH = 380;
    public static final double STEP_RUNNING_WIDTH = 320;
    public static final double STEP_RUNNING_MAX_WIDTH = 560;
    // The light moving over the running one. The gradient in app.css repeats every
    // SHIMMER_PERIOD pixels - change both together.
    public static final double SHIMMER_PERIOD = 480;
    public static final double SHIMMER_SECONDS = 9;
    // It moves under 2 pixels per frame even so; every frame saved is CPU time, and a dev server
    // keeps this going all day.
    public static final double SHIMMER_FPS = 30;

    // Notes - tooltip and dialog
    public static final int NOTE_TOOLTIP_MAX_WIDTH = 380;
    public static final int NOTE_TOOLTIP_SHOW_DELAY_MS = 150;
    public static final int NOTE_DIALOG_WIDTH = 460;

    // Linked projects (eashell.json)
    // Quiet period after the last change event before a linked file is re-read - one save
    // fires several events, and an agent may write the file in more than one step.
    public static final int PROJECT_RELOAD_DEBOUNCE_MS = 300;
    // Written into a newly created eashell.json so editors and AI agents can validate it.
    public static final String PROJECT_SCHEMA_URL =
            "https://raw.githubusercontent.com/SamuiRo/EAShell/master/docs/eashell.schema.json";

    // UI texts - only the brand. Everything a user reads lives in the translation bundles
    // (src/main/resources/i18n/messages*.properties), looked up through I18n.t(key).
    public static final String APP_TITLE = "EA Shell";

    private Constants() {} // Prevent instantiation
}