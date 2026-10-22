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
    public static final int MAX_BUFFER_SIZE = 10000;
    public static final int UI_UPDATE_INTERVAL_MS = 100;
    public static final int READER_BUFFER_SIZE = 8192;
    public static final int FLUSH_THRESHOLD = 4096;

    // Process settings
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
    public static final double SPLIT_PANE_DIVIDER_POSITION = 0.4;
    public static final double SCROLL_SPEED_FACTOR = 4;
    // Restored geometry smaller than this is treated as garbage and ignored.
    public static final int MIN_WINDOW_WIDTH = 600;
    public static final int MIN_WINDOW_HEIGHT = 400;
    public static final int SETTINGS_DIALOG_WIDTH = 460;
    public static final int HELP_DIALOG_WIDTH = 620;
    public static final int HELP_DIALOG_HEIGHT = 480;

    // Console font sizes offered in Settings. Each needs a matching .console-font-<n> rule in
    // app.css - JavaFX CSS has no variables for sizes, only for colors.
    public static final List<Integer> CONSOLE_FONT_SIZES = List.of(10, 11, 12, 13, 14, 16, 18, 20);
    public static final int DEFAULT_CONSOLE_FONT_SIZE = 12;
    public static final String CONSOLE_FONT_CLASS_PREFIX = "console-font-";

    // Notes - the (?) badge's tooltip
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
    public static final String TITLE_LABEL = "⚡ Shell";

    // Emojis
    public static final String STATUS_RUNNING = "🟢";
    public static final String STATUS_QUEUED = "🟡";
    public static final String STATUS_STOPPED = "⚫";
    public static final String STATUS_SUCCESS = "✓";
    public static final String STATUS_ERROR = "✗";
    public static final String STATUS_TERMINATED = "⏹";

    private Constants() {} // Prevent instantiation
}