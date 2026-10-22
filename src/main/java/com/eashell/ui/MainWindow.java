package com.eashell.ui;

import com.eashell.model.AppSettings;
import com.eashell.model.GroupNotesRepository;
import com.eashell.model.ProjectFile;
import com.eashell.model.ProjectFile.LinkedProject;
import com.eashell.model.ScriptEntry;
import com.eashell.model.ScriptRepository;
import com.eashell.model.SettingsRepository;
import com.eashell.service.ProcessRunner;
import com.eashell.service.ProjectFileWatcher;
import com.eashell.ui.components.OutputPanel;
import com.eashell.ui.components.ScriptListPanel;
import com.eashell.ui.components.TopBar;
import com.eashell.ui.dialogs.DeleteConfirmDialog;
import com.eashell.ui.dialogs.DialogButtons;
import com.eashell.ui.dialogs.HelpDialog;
import com.eashell.ui.dialogs.NoteDialog;
import com.eashell.ui.dialogs.ScriptDialog;
import com.eashell.ui.dialogs.SettingsDialog;
import com.eashell.util.AppPaths;
import com.eashell.util.Constants;
import com.eashell.util.I18n;
import com.eashell.util.Language;
import com.eashell.util.StyleManager;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyIntegerWrapper;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TextArea;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.BorderPane;
import javafx.stage.DirectoryChooser;
import javafx.stage.Screen;
import javafx.stage.Stage;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * MAIN APPLICATION WINDOW
 *
 * Responsible for creating and managing the entire UI of the application.
 * Combines all components and handles all user actions.
 *
 * Window structure:
 * ┌──────────────────────────────────────────────────────────┐
 * │ TopBar: ⚡ Shell  Running: 2  [+ NEW] [⏹ STOP ALL] [⚙] [?] │ <- Top panel
 * ├────────────────────────┬─────────────────────────────────┤
 * │ ScriptListPanel        │ OutputPanel                     │
 * │ ┌────────────────────┐ │ ┌─────────────────────────────┐ │
 * │ │ [ScriptCard 1]     │ │ │ [Tab1] [Tab2]               │ │
 * │ │ [ScriptCard 2]     │ │ │ ┌─────────────────────────┐ │ │
 * │ │ [ScriptCard 3]     │ │ │ │ Console output          │ │ │
 * │ │ ...                │ │ │ │ ...                     │ │ │
 * │ └────────────────────┘ │ │ └─────────────────────────┘ │ │
 * │                        │ │ [⏹ STOP] [🗑 CLEAR]         │ │
 * │                        │ └─────────────────────────────┘ │
 * └────────────────────────┴─────────────────────────────────┘
 *         40%       |               60%
 *         Left      |               Right
 *         panel     |               panel
 */
public class MainWindow {
    // Main JavaFX window
    private final Stage primaryStage;

    // Repository for saving/loading scripts from JSON file
    private final ScriptRepository repository;

    // Notes for the user's own groups (group_notes.json); script notes live on ScriptEntry
    private final GroupNotesRepository groupNotes;

    // Map of active or queued processes: script_id -> ProcessRunner (keyed by ScriptEntry.getId(),
    // NOT the display name - see CLAUDE.md rule 2).
    // ConcurrentHashMap because there can be concurrent access from different threads
    private final Map<String, ProcessRunner> runningProcesses;

    // runningProcesses.size() as an observable value for TopBar's "Running: N" label. Every
    // mutation of the map happens on the FX thread and is followed by syncRunningCount().
    private final ReadOnlyIntegerWrapper runningCount = new ReadOnlyIntegerWrapper(0);

    // Thread pool for executing scripts in the background
    private final ExecutorService executorService;

    // User preferences + remembered window geometry (settings.json, separate from the scripts)
    private final SettingsRepository settingsRepository;
    private final AppSettings settings;

    // Linked projects (eashell.json files), keyed by the file's absolute path, in the order of
    // settings.getLinkedProjects(). Reloaded whenever the watcher reports a change.
    private final Map<Path, LinkedProject> linkedProjects = new LinkedHashMap<>();
    private final Map<Path, PauseTransition> pendingReloads = new HashMap<>();
    private ProjectFileWatcher projectWatcher; // null if the OS refused a WatchService - no live reload then

    // UI components
    private BorderPane root;                 // Scene root - carries the console-font-<n> class
    private SplitPane splitPane;             // Left/right divider, remembered across runs
    private ScriptListPanel scriptListPanel; // Left panel with script list
    private OutputPanel outputPanel;         // Right panel with output

    public MainWindow(Stage primaryStage) {
        this.primaryStage = primaryStage;
        this.repository = new ScriptRepository();
        this.groupNotes = new GroupNotesRepository();
        this.runningProcesses = new ConcurrentHashMap<>();
        this.settingsRepository = new SettingsRepository();
        this.settings = settingsRepository.load();

        // Before anything is built, so every dialog opened later already uses the chosen theme.
        StyleManager.setTheme(settings.getTheme());

        // Bounded so running a whole group of scripts can't spawn unlimited threads,
        // OS processes and console tabs at once - excess runs just queue.
        this.executorService = Executors.newFixedThreadPool(Constants.MAX_CONCURRENT_SCRIPTS, r -> {
            Thread t = new Thread(r);
            t.setDaemon(true); // Daemon threads terminate when the application closes
            return t;
        });

        try {
            this.projectWatcher = new ProjectFileWatcher(this::onProjectFileChanged);
        } catch (IOException e) {
            System.err.println("Live reload of linked projects unavailable: " + e.getMessage());
        }
    }

    /**
     * WINDOW DISPLAY
     *
     * Main method that creates the entire UI and shows the window.
     * Called from main() when starting the application.
     */
    public void show() {
        primaryStage.setTitle(Constants.APP_TITLE // "EA Shell"
                + (AppPaths.isPortable() ? I18n.t("app.portableSuffix") : ""));

        // Data file was invalid JSON and got reset - tell the user before anything else,
        // since otherwise an empty script list with no explanation looks like data loss.
        if (repository.wasDataFileCorrupt()) {
            DialogButtons.messageBox(Alert.AlertType.WARNING,
                    I18n.t("app.dataCorrupt", repository.getCorruptDataFileBackupPath())).showAndWait();
        }

        // === MAIN CONTAINER (BorderPane) ===
        // Allows positioning elements: top, center, bottom, left, right
        root = new BorderPane();
        root.getStyleClass().add("app-root"); // Dark gradient background

        // === TOP PANEL ===
        TopBar topBar = new TopBar(
                this::handleAddScript,      // Callback for "+ NEW SCRIPT" button
                this::handleStopAll,        // Callback for "⏹ STOP ALL" button
                this::handleOpenSettings,   // Callback for "⚙ SETTINGS" button
                this::handleOpenHelp,       // Callback for "? HELP" button
                runningCount.getReadOnlyProperty() // "Running: N", updated on every change
        );
        root.setTop(topBar); // Position at top

        // === SPLIT PANEL (SplitPane) ===
        // Allows resizing left/right sections by dragging the divider
        // Styled via the .split-pane rule in app.css - SplitPane already carries that
        // style class by default, nothing to add here.
        splitPane = new SplitPane();

        // === LEFT PANEL - SCRIPT LIST ===
        scriptListPanel = new ScriptListPanel(
                this::handleRunScript,      // Callback when "▶ RUN" is clicked
                this::handleEditScript,     // Callback when "✎ EDIT" is clicked
                this::handleDeleteScript,   // Callback when "✖ DELETE" is clicked
                this::handleRunGroup,       // Callback when a group's "▶ RUN GROUP" is clicked
                this::handleLinkProject,    // Callback for "🔗 LINK PROJECT"
                this::handleUnlinkProject,  // Callback for a linked group's "UNLINK"
                this::handleEditScriptNote, // Callback for a script card's (?) badge
                this::handleEditGroupNote   // Callback for a group header's (?) badge
        );

        // === RIGHT PANEL - CONSOLE OUTPUT ===
        outputPanel = new OutputPanel();

        // Add panels to SplitPane
        splitPane.getItems().addAll(scriptListPanel, outputPanel);

        // Initial divider position: the remembered one, else 40% left / 60% right
        boolean restoreDivider = settings.isRememberWindow() && settings.getDividerPosition() != null;
        splitPane.setDividerPositions(restoreDivider
                ? settings.getDividerPosition()
                : Constants.SPLIT_PANE_DIVIDER_POSITION); // 0.4 = 40%

        root.setCenter(splitPane); // Position in center

        // === CREATE SCENE AND WINDOW ===
        Scene scene = new Scene(root, Constants.WINDOW_WIDTH, Constants.WINDOW_HEIGHT); // 1400x800
        // app.css + the active theme's palette, kept in sync whenever the theme changes
        StyleManager.attachStylesheets(scene);
        primaryStage.setScene(scene);
        applyVisualSettings(settings);
        registerShortcuts(scene);
        restoreWindowGeometry();

        // Window close handler - remember geometry, then stop all processes
        primaryStage.setOnCloseRequest(e -> {
            saveWindowState();
            cleanup();
        });

        // Load linked projects' eashell.json files and start watching them
        for (String linked : settings.getLinkedProjects()) {
            Path file = Path.of(linked).toAbsolutePath().normalize();
            linkedProjects.put(file, ProjectFile.load(file));
            watchProject(file);
        }

        // Load scripts from JSON file
        refreshScriptList();

        // Show window
        primaryStage.show();
    }

    // =========================================================================
    // USER ACTION HANDLERS
    // =========================================================================

    /**
     * ADD NEW SCRIPT
     *
     * Called when the "+ NEW SCRIPT" button in TopBar is clicked.
     * Opens a dialog for entering new script data.
     */
    private void handleAddScript() {
        // Show dialog and get Optional<ScriptEntry>
        ScriptDialog.showAddDialog(repository.getAll()).ifPresent(entry -> {
            repository.add(entry);        // Save to JSON
            refreshScriptList();          // Update card list
        });
    }

    /**
     * EDIT SCRIPT
     *
     * Called when the "✎ EDIT" button on a script card is clicked.
     * Opens a dialog with pre-filled data.
     */
    private void handleEditScript(ScriptEntry entry) {
        // Show edit dialog with existing data
        ScriptDialog.showEditDialog(entry, repository.getAll()).ifPresent(newEntry -> {
            repository.update(entry, newEntry); // Update in JSON
            refreshScriptList();                // Update card list
        });
    }

    /**
     * EDIT A SCRIPT'S NOTE
     *
     * Called from the (?) badge on a user script's card - a quicker path than the full edit
     * dialog, which also has the note field. Keeps the id (rule 2) via ScriptEntry.copy().
     */
    private void handleEditScriptNote(ScriptEntry entry) {
        if (entry.isLinked()) {
            return; // linked notes come from eashell.json; their badge isn't editable anyway
        }
        NoteDialog.show(primaryStage, I18n.t("note.header.script", entry.getName()), entry.getNote())
                .ifPresent(note -> {
                    ScriptEntry updated = entry.copy();
                    updated.setNote(note);
                    repository.update(entry, updated);
                    refreshScriptList();
                });
    }

    /**
     * EDIT A GROUP'S NOTE
     *
     * Called from the (?) badge in a user group's header. group is ScriptEntry.group as
     * stored (null = Ungrouped).
     */
    private void handleEditGroupNote(String group) {
        String label = group == null ? I18n.t("scripts.ungrouped") : group;
        NoteDialog.show(primaryStage, I18n.t("note.header.group", label), groupNotes.get(group))
                .ifPresent(note -> {
                    groupNotes.set(group, note);
                    refreshScriptList();
                });
    }

    /**
     * DELETE SCRIPT
     *
     * Called when the "✖ DELETE" button on a script card is clicked.
     * Shows confirmation dialog before deletion.
     */
    private void handleDeleteScript(ScriptEntry entry) {
        // Show confirmation dialog (unless turned off in Settings)
        if (!settings.isConfirmDelete() || DeleteConfirmDialog.confirm(entry)) {
            repository.remove(entry);    // Remove from JSON
            refreshScriptList();         // Update card list
        }
    }

    /**
     * RUN SCRIPT
     *
     * Called when the "▶ RUN" button on a script card is clicked.
     *
     * Algorithm:
     * 1. Check if script is not already running
     * 2. Create ProcessRunner
     * 3. Create tab in OutputPanel
     * 4. Submit ProcessRunner to the (bounded) executor
     * 5. Mark the card queued (🟡) - ProcessRunner.run() itself fires the 🟢 "actually
     *    running" update as its first action, once the pool has a free thread for it
     */
    private void handleRunScript(ScriptEntry entry) {
        // Check if script is already running (or queued)
        if (runningProcesses.containsKey(entry.getId())) {
            DeleteConfirmDialog.showAlreadyRunning(); // Show warning
            return;
        }

        // === STEP 1: CREATE RUNNER ===
        // Initially create ProcessRunner without outputArea and tab
        ProcessRunner runner = new ProcessRunner(entry, null, null, this::updateScriptStatus);

        // === STEP 2: CREATE TAB IN RIGHT PANEL ===
        // Pass runner to outputPanel for tab creation
        Tab outputTab = outputPanel.createOutputTab(
                entry,
                runner,  // Now passing the actual runner!
                this::updateScriptStatus // Callback for updating card status
        );

        // === STEP 3: GET TEXTAREA FROM TAB ===
        // Needed so ProcessRunner can write output to this area
        TextArea outputArea = outputPanel.getOutputAreaFromTab(outputTab);

        // === STEP 4: UPDATE RUNNER WITH CORRECT REFERENCES ===
        runner.setOutputArea(outputArea); // Set where to write output
        runner.setTab(outputTab);         // Set tab for updating title

        // === STEP 5: SAVE RUNNER IN MAP ===
        runningProcesses.put(entry.getId(), runner);
        syncRunningCount();

        // === STEP 6: MARK QUEUED ON CARD (⚫ -> 🟡) ===
        // Not "running" yet - the bounded pool (MAX_CONCURRENT_SCRIPTS) may not have a free
        // thread for it right away, and claiming 🟢 before a single command has actually
        // started would be misleading (and would inflate "Running: N" for work not yet begun).
        scriptListPanel.updateScriptQueuedStatus(entry.getId());

        // === STEP 7: SUBMIT TO EXECUTOR ===
        // ProcessRunner implements Runnable; excess submissions beyond the pool size queue here.
        executorService.submit(runner);
    }

    /**
     * RUN A WHOLE GROUP
     *
     * Called when a group's "▶ RUN GROUP" button is clicked. Silently skips scripts that are
     * already running (or queued) instead of firing handleRunScript's blocking "already
     * running" dialog once per hit - that warning is the right behavior for an explicit
     * single-card click, not for a bulk action over a whole group.
     */
    private void handleRunGroup(List<ScriptEntry> entries) {
        entries.stream()
                .filter(entry -> !runningProcesses.containsKey(entry.getId()))
                .forEach(this::handleRunScript);
    }

    /**
     * STOP ALL SCRIPTS
     *
     * Called when the "⏹ STOP ALL" button in TopBar is clicked.
     * Stops all active processes and updates statuses on cards.
     */
    private void handleStopAll() {
        // Stop all processes
        runningProcesses.values().forEach(ProcessRunner::stop);
        runningProcesses.clear(); // Clear map
        syncRunningCount();

        // Update statuses on all cards (🟢 -> ⚫)
        scriptListPanel.getStatusLabels().forEach((id, label) ->
                StyleManager.setStoppedStatus(label)
        );
    }

    /**
     * OPEN SETTINGS
     *
     * Called from the "⚙ SETTINGS" button or Ctrl+,. The dialog previews visual changes
     * live through applyVisualSettings; on Cancel the saved settings are re-applied, which
     * undoes the preview.
     */
    private void handleOpenSettings() {
        SettingsDialog.show(primaryStage, settings, this::applyVisualSettings).ifPresentOrElse(edited -> {
            boolean languageChanged = edited.getLanguage() != settings.getLanguage();
            settings.applyPreferencesFrom(edited);
            if (!settings.isRememberWindow()) {
                settings.clearWindowGeometry(); // don't keep stale geometry around unused
            }
            settingsRepository.save(settings);
            applyVisualSettings(settings);
            if (languageChanged) {
                // The UI language is fixed for the session (see I18n) - say so, in the
                // language the user just picked, since that's the one they can read.
                Language picked = settings.getLanguage();
                Language current = I18n.getLanguage();
                I18n.setLanguage(picked);
                Alert alert = DialogButtons.messageBox(Alert.AlertType.INFORMATION,
                        I18n.t("settings.restart.content", picked.toString()));
                alert.setHeaderText(I18n.t("settings.restart.title"));
                alert.initOwner(primaryStage);
                I18n.setLanguage(current);
                alert.showAndWait();
            }
        }, () -> applyVisualSettings(settings));
    }

    /**
     * LINK A PROJECT
     *
     * Called from "🔗 LINK PROJECT" or Ctrl+L. The user picks a project folder; its
     * eashell.json becomes a read-only group that live-reloads. If the folder has no
     * eashell.json yet, offers to create an empty one (with the $schema reference, so an AI
     * agent or an editor knows the format) - the usual first step before asking an agent to
     * fill it in.
     */
    private void handleLinkProject() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle(I18n.t("project.link.chooserTitle"));
        File dir = chooser.showDialog(primaryStage);
        if (dir == null) {
            return;
        }
        Path file = dir.toPath().resolve(ProjectFile.FILE_NAME).toAbsolutePath().normalize();

        if (linkedProjects.containsKey(file)) {
            DialogButtons.messageBox(Alert.AlertType.INFORMATION,
                    I18n.t("project.alreadyLinked", file.toString())).showAndWait();
            return;
        }

        if (!Files.exists(file)) {
            ButtonType create = DialogButtons.ok();
            Alert ask = new Alert(Alert.AlertType.CONFIRMATION,
                    I18n.t("project.create.content", file.toString()), create, DialogButtons.cancel());
            ask.setTitle(Constants.APP_TITLE);
            ask.setHeaderText(I18n.t("project.create.header"));
            ask.initOwner(primaryStage);
            if (ask.showAndWait().orElse(null) != create) {
                return;
            }
            try {
                Files.writeString(file, starterProjectFile(dir.getName()), StandardCharsets.UTF_8);
            } catch (IOException e) {
                DialogButtons.messageBox(Alert.AlertType.ERROR,
                        I18n.t("project.error.create", e.getMessage())).showAndWait();
                return;
            }
        }

        settings.getLinkedProjects().add(file.toString());
        settingsRepository.save(settings);
        linkedProjects.put(file, ProjectFile.load(file));
        watchProject(file);
        refreshScriptList();
    }

    /**
     * UNLINK A PROJECT
     *
     * Removes the group from the list and stops watching the file - the file itself is left
     * untouched. Scripts of that project that are still running keep running in their tabs.
     */
    private void handleUnlinkProject(Path file) {
        settings.getLinkedProjects().remove(file.toString());
        settingsRepository.save(settings);
        linkedProjects.remove(file);
        PauseTransition pending = pendingReloads.remove(file);
        if (pending != null) {
            pending.stop();
        }
        if (projectWatcher != null) {
            projectWatcher.unwatch(file);
        }
        refreshScriptList();
    }

    private void watchProject(Path file) {
        if (projectWatcher == null) {
            return;
        }
        try {
            projectWatcher.watch(file);
        } catch (IOException e) {
            // Folder missing (e.g. a removable drive) - the group shows the "file not found"
            // problem from ProjectFile.load; there's simply no live reload for it this session.
            System.err.println("Cannot watch " + file + ": " + e.getMessage());
        }
    }

    /**
     * LIVE RELOAD
     *
     * Called on the watcher's thread, usually several times for one save. Hops to the FX
     * thread and waits until the file has been quiet for PROJECT_RELOAD_DEBOUNCE_MS, so an
     * agent writing the file in pieces causes one reload, of the finished file.
     */
    private void onProjectFileChanged(Path file) {
        Platform.runLater(() -> {
            if (!linkedProjects.containsKey(file)) {
                return; // unlinked meanwhile
            }
            PauseTransition pending = pendingReloads.computeIfAbsent(file, f -> {
                PauseTransition p = new PauseTransition(
                        javafx.util.Duration.millis(Constants.PROJECT_RELOAD_DEBOUNCE_MS));
                p.setOnFinished(e -> {
                    pendingReloads.remove(f);
                    reloadProject(f);
                });
                return p;
            });
            pending.playFromStart();
        });
    }

    /**
     * Re-reads one linked file. If it can't be read or parsed right now (an agent mid-write,
     * a syntax error), the last good scripts stay on screen with the error shown above them
     * instead of the whole group emptying out.
     */
    private void reloadProject(Path file) {
        if (!linkedProjects.containsKey(file)) {
            return;
        }
        LinkedProject fresh = ProjectFile.load(file);
        LinkedProject previous = linkedProjects.get(file);
        if (fresh.fatal() && previous != null && !previous.scripts().isEmpty() && Files.exists(file)) {
            List<String> problems = new ArrayList<>(fresh.problems());
            problems.add(I18n.t("project.keptPrevious"));
            fresh = new LinkedProject(file, previous.group(), previous.note(), previous.scripts(),
                    List.copyOf(problems), true);
        }
        linkedProjects.put(file, fresh);
        refreshScriptList();
    }

    private static String starterProjectFile(String folderName) {
        JsonObject root = new JsonObject();
        root.addProperty("$schema", Constants.PROJECT_SCHEMA_URL);
        root.addProperty("group", folderName);
        root.add("scripts", new JsonArray());
        return new GsonBuilder().setPrettyPrinting().create().toJson(root) + System.lineSeparator();
    }

    /**
     * OPEN HELP
     *
     * Called from the "? HELP" button or F1.
     */
    private void handleOpenHelp() {
        HelpDialog.show(primaryStage);
    }

    /**
     * APPLY VISUAL SETTINGS
     *
     * Theme, console font size and line wrapping. Used both for the saved settings and for
     * the Settings dialog's not-yet-saved live preview.
     */
    private void applyVisualSettings(AppSettings s) {
        StyleManager.setTheme(s.getTheme());
        root.getStyleClass().removeIf(c -> c.startsWith(Constants.CONSOLE_FONT_CLASS_PREFIX));
        root.getStyleClass().add(Constants.CONSOLE_FONT_CLASS_PREFIX + s.getConsoleFontSize());
        outputPanel.setWrapText(s.isWrapConsoleText());
    }

    /**
     * KEYBOARD SHORTCUTS
     *
     * Ctrl+N new script, Ctrl+, settings, F1 help, Ctrl+L link project. Keep HelpContent.shortcuts() in sync.
     */
    private void registerShortcuts(Scene scene) {
        scene.getAccelerators().put(
                new KeyCodeCombination(KeyCode.N, KeyCombination.SHORTCUT_DOWN), this::handleAddScript);
        scene.getAccelerators().put(
                new KeyCodeCombination(KeyCode.COMMA, KeyCombination.SHORTCUT_DOWN), this::handleOpenSettings);
        scene.getAccelerators().put(
                new KeyCodeCombination(KeyCode.F1), this::handleOpenHelp);
        scene.getAccelerators().put(
                new KeyCodeCombination(KeyCode.L, KeyCombination.SHORTCUT_DOWN), this::handleLinkProject);
    }

    /**
     * RESTORE WINDOW GEOMETRY
     *
     * Size always comes back if remembered; position only if it still lands on a connected
     * screen (a monitor unplugged since last time would otherwise open the window off-screen).
     */
    private void restoreWindowGeometry() {
        if (!settings.isRememberWindow() || !settings.hasWindowGeometry()) {
            return;
        }
        double x = settings.getWindowX();
        double y = settings.getWindowY();
        double w = settings.getWindowWidth();
        double h = settings.getWindowHeight();

        primaryStage.setWidth(w);
        primaryStage.setHeight(h);
        if (!Screen.getScreensForRectangle(x, y, w, h).isEmpty()) {
            primaryStage.setX(x);
            primaryStage.setY(y);
        }
        primaryStage.setMaximized(settings.isWindowMaximized());
    }

    /**
     * SAVE WINDOW STATE
     *
     * Called on window close. While maximized the stage reports the maximized bounds, so the
     * last normal geometry is kept as-is and only the maximized flag is updated - that way
     * un-maximizing after the next start returns to the size the user actually chose.
     */
    private void saveWindowState() {
        if (!settings.isRememberWindow()) {
            return;
        }
        settings.setWindowMaximized(primaryStage.isMaximized());
        if (!primaryStage.isMaximized() && !primaryStage.isIconified()) {
            settings.setWindowGeometry(primaryStage.getX(), primaryStage.getY(),
                    primaryStage.getWidth(), primaryStage.getHeight());
        }
        double[] dividers = splitPane.getDividerPositions();
        if (dividers.length > 0) {
            settings.setDividerPosition(dividers[0]);
        }
        settingsRepository.save(settings);
    }

    /**
     * UPDATE SCRIPT STATUS ON CARD
     *
     * Called when:
     * - Script starts (running = true)
     * - Script finishes (running = false)
     * - User closes tab (running = false)
     *
     * @param scriptId - stable script id (ScriptEntry.getId()), not the display name
     * @param running - whether script is running
     */
    private void updateScriptStatus(String scriptId, boolean running) {
        // Update UI in JavaFX main thread
        Platform.runLater(() -> {
            // Update status indicator on card (⚫/🟢)
            scriptListPanel.updateScriptStatus(scriptId, running);

            // If script stopped - remove from active processes map
            if (!running) {
                runningProcesses.remove(scriptId);
                syncRunningCount();
            }
        });
    }

    /** Publishes runningProcesses.size() to TopBar. FX thread only. */
    private void syncRunningCount() {
        runningCount.set(runningProcesses.size());
    }

    /**
     * UPDATE SCRIPT CARD LIST
     *
     * Loads all scripts from JSON file and displays them as cards.
     * Called after adding/editing/deleting a script.
     */
    private void refreshScriptList() {
        scriptListPanel.refresh(repository.getAll(), new ArrayList<>(linkedProjects.values()), groupNotes.getAll());

        // refresh() rebuilds every card from scratch, so freshly built cards start
        // stopped even for scripts that are still running (or queued) - reapply the
        // authoritative state from runningProcesses. isRunning() is false for a runner that's
        // been submitted but not yet dequeued by the bounded pool (process is still null).
        runningProcesses.forEach((id, runner) -> {
            if (runner.isRunning()) {
                scriptListPanel.updateScriptStatus(id, true);
            } else {
                scriptListPanel.updateScriptQueuedStatus(id);
            }
        });
    }

    /**
     * CLEANUP RESOURCES ON APPLICATION CLOSE
     *
     * Called when user closes the window.
     * Stops all processes and shuts down thread pool.
     */
    private void cleanup() {
        // Stop all active scripts
        handleStopAll();

        if (projectWatcher != null) {
            projectWatcher.close();
        }

        // Shut down thread pool
        executorService.shutdownNow();

        try {
            // Wait maximum 5 seconds for all threads to terminate
            executorService.awaitTermination(
                    Constants.EXECUTOR_SHUTDOWN_TIMEOUT_SECONDS,
                    TimeUnit.SECONDS
            );
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}