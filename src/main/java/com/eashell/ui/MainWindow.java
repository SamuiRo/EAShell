package com.eashell.ui;

import com.eashell.model.AppSettings;
import com.eashell.model.GroupNotesRepository;
import com.eashell.model.ProjectFile;
import com.eashell.model.ProjectFile.LinkedProject;
import com.eashell.model.ScriptEntry;
import com.eashell.model.ScriptRepository;
import com.eashell.model.SettingsRepository;
import com.eashell.service.ProjectFileWatcher;
import com.eashell.service.ScriptRun;
import com.eashell.ui.components.ScriptListPanel;
import com.eashell.ui.components.ScriptPanel;
import com.eashell.ui.dialogs.Dialogs;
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
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.application.HostServices;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.SplitPane;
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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * MAIN APPLICATION WINDOW
 *
 * Creates the window, owns the data and the running processes, and is the only mediator
 * between the components: they call back here and never know about each other.
 *
 * Window structure:
 * ┌──────────────────┬──────────────────────────────────────────┐
 * │ ScriptListPanel  │ ScriptPanel                              │
 * │                  │                                          │
 * │ [Find] [+ Add]   │ Web                [restart] [Stop] [⋯]  │
 * │ ▾ Shop App       │ Running, 4:05   P:\shop-app\web          │
 * │   API server     │ ( ✓ npm install )( npm run dev )         │
 * │   Web  ──────────┘                                          │ <- the selected row runs
 * │   Tests          ┌                                          │    into the panel
 * │ ▾ Services       │ console output                           │
 * │   Database       │ ...                                      │
 * │ 2 running   ⚙ ?  │ [answer the program]                     │
 * └──────────────────┴──────────────────────────────────────────┘
 *    LIST_WIDTH px      everything else
 *
 * The list is the navigation: it shows every script's state, the panel shows one script - its
 * commands, its latest run and that run's output.
 */
public class MainWindow implements ScriptListPanel.Actions, ScriptPanel.Actions {
    private final Stage primaryStage;
    private final HostServices hostServices;

    // Repository for saving/loading scripts from JSON file
    private final ScriptRepository repository;

    // Notes for the user's own groups (group_notes.json); script notes live on ScriptEntry
    private final GroupNotesRepository groupNotes;

    // The latest run of every script started since EAShell was opened, finished ones included:
    // script_id -> run (keyed by ScriptEntry.getId(), NOT the display name - see CLAUDE.md
    // rule 2). FX thread only.
    private final Map<String, ScriptRun> runs = new HashMap<>();
    private final Set<String> restarting = new HashSet<>(); // start again once the stop is through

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
    private ScriptListPanel listPanel;
    private ScriptPanel scriptPanel;
    private String selectedId;               // the script shown in scriptPanel

    // Refreshes the elapsed times; plays only while something runs.
    private final Timeline clock = new Timeline(new KeyFrame(javafx.util.Duration.seconds(1), e -> {
        listPanel.tick();
        scriptPanel.tick();
    }));

    public MainWindow(Stage primaryStage, HostServices hostServices) {
        this.primaryStage = primaryStage;
        this.hostServices = hostServices;
        this.repository = new ScriptRepository();
        this.groupNotes = new GroupNotesRepository();
        this.settingsRepository = new SettingsRepository();
        this.settings = settingsRepository.load();
        clock.setCycleCount(Animation.INDEFINITE);

        // Before anything is built, so every dialog opened later already uses the chosen theme.
        StyleManager.setTheme(settings.getTheme());

        // Bounded so running a whole group of scripts can't spawn unlimited threads and
        // OS processes at once - excess runs just wait.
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
     * Creates the entire UI and shows the window. Called once, when the application starts.
     */
    public void show() {
        primaryStage.setTitle(Constants.APP_TITLE // "EA Shell"
                + (AppPaths.isPortable() ? I18n.t("app.portableSuffix") : ""));

        // Data file was invalid JSON and got reset - tell the user before anything else,
        // since otherwise an empty script list with no explanation looks like data loss.
        if (repository.wasDataFileCorrupt()) {
            Dialogs.message(null, I18n.t("app.dataCorrupt.title"),
                    I18n.t("app.dataCorrupt", repository.getCorruptDataFileBackupPath()));
        }

        // === LIST | SCRIPT ===
        listPanel = new ScriptListPanel(this);
        listPanel.setMinWidth(Constants.LIST_MIN_WIDTH);
        listPanel.setMaxWidth(Constants.LIST_MAX_WIDTH);
        scriptPanel = new ScriptPanel(this);
        scriptPanel.setMinWidth(0);
        SplitPane splitPane = new SplitPane(listPanel, scriptPanel);
        SplitPane.setResizableWithParent(listPanel, false); // the window's extra width is the console's

        root = new BorderPane(splitPane);
        root.getStyleClass().add("app-root");

        // === CREATE SCENE AND WINDOW ===
        Scene scene = new Scene(root, Constants.WINDOW_WIDTH, Constants.WINDOW_HEIGHT);
        // app.css + the active theme's palette, kept in sync whenever the theme changes
        StyleManager.attachStylesheets(scene);
        primaryStage.setScene(scene);
        primaryStage.setMinWidth(Constants.MIN_WINDOW_WIDTH);
        primaryStage.setMinHeight(Constants.MIN_WINDOW_HEIGHT);
        applyVisualSettings(settings);
        registerShortcuts(scene);
        restoreWindowGeometry();

        // Nobody sees the light moving in a minimized window
        primaryStage.iconifiedProperty().addListener((obs, was, is) ->
                scriptPanel.setAnimated(settings.isAnimations() && !is));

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

        refreshScriptList();
        primaryStage.show();

        // A divider position is a fraction, so the width in pixels can only be turned into one
        // once the window has its real size.
        double listWidth = settings.isRememberWindow() && settings.getListWidth() != null
                ? settings.getListWidth() : Constants.LIST_WIDTH;
        splitPane.setDividerPositions(listWidth / splitPane.getWidth());
        Platform.runLater(listPanel::focusList);
    }

    // =========================================================================
    // SELECTING AND RUNNING
    // =========================================================================

    @Override
    public void select(ScriptEntry entry) {
        selectedId = entry.getId();
        listPanel.setSelected(selectedId);
        scriptPanel.show(entry, runs.get(selectedId));
    }

    /** Run, or stop if it is running: the one button every script has. */
    @Override
    public void toggle(ScriptEntry entry) {
        ScriptRun run = runs.get(entry.getId());
        if (run != null && run.isActive()) {
            restarting.remove(entry.getId());
            run.stop();
        } else {
            start(entry);
        }
    }

    /**
     * Stop, then start again with the script as it is now (it may have been edited since). The
     * second half happens in onRunChanged, when the old processes are really gone - a dev
     * server started earlier would find its port still taken.
     */
    @Override
    public void restart(ScriptEntry entry) {
        ScriptRun run = runs.get(entry.getId());
        if (run != null && run.isActive()) {
            restarting.add(entry.getId());
            run.stop();
        } else {
            start(entry);
        }
    }

    /**
     * Starts a script. Its run is "waiting" until the bounded pool has a free thread for it -
     * ProcessRunner itself reports the moment it really begins.
     */
    private void start(ScriptEntry entry) {
        ScriptRun run = runs.computeIfAbsent(entry.getId(), id -> {
            ScriptRun fresh = new ScriptRun(id);
            fresh.revisionProperty().addListener((obs, old, now) -> onRunChanged(fresh));
            return fresh;
        });
        if (!run.isActive()) {
            executorService.submit(run.prepare(entry));
        }
    }

    /** Starts every script of a group that isn't running or waiting already. */
    @Override
    public void runGroup(List<ScriptEntry> entries) {
        entries.forEach(this::start);
    }

    @Override
    public void stopAll() {
        restarting.clear();
        runs.values().forEach(ScriptRun::stop);
    }

    private void onRunChanged(ScriptRun run) {
        String id = run.getScriptId();
        listPanel.updateRun(run);
        if (id.equals(selectedId)) {
            scriptPanel.update(run);
        }
        if (runs.values().stream().anyMatch(ScriptRun::isActive)) {
            clock.play();
        } else {
            clock.stop();
        }
        if (!run.isActive()) {
            boolean again = restarting.remove(id);
            // After the current event: the run is still telling its listeners about this one.
            Platform.runLater(() -> {
                ScriptEntry entry = findEntry(id);
                if (entry == null) {
                    refreshScriptList(); // it was only listed because it was running
                } else if (again) {
                    start(entry);
                }
            });
        }
    }

    // =========================================================================
    // EDITING THE LIST
    // =========================================================================

    @Override
    public void newScript() {
        ScriptDialog.showAddDialog(primaryStage, repository.getAll()).ifPresent(entry -> {
            repository.add(entry);
            selectedId = entry.getId();
            refreshScriptList();
        });
    }

    @Override
    public void edit(ScriptEntry entry) {
        ScriptDialog.showEditDialog(primaryStage, entry, repository.getAll()).ifPresent(newEntry -> {
            repository.update(entry, newEntry);
            refreshScriptList();
        });
    }

    @Override
    public void move(ScriptEntry entry, String group, ScriptEntry before) {
        repository.move(entry, group, before);
        refreshScriptList();
    }

    /** A quicker path than the full edit dialog. Keeps the id (rule 2) via ScriptEntry.copy(). */
    @Override
    public void editNote(ScriptEntry entry) {
        if (entry.isLinked()) {
            return; // linked notes come from eashell.json
        }
        NoteDialog.show(primaryStage, I18n.t("note.header.script", entry.getName()), entry.getNote())
                .ifPresent(note -> {
                    ScriptEntry updated = entry.copy();
                    updated.setNote(note);
                    repository.update(entry, updated);
                    refreshScriptList();
                });
    }

    /** @param group ScriptEntry.group as stored (null = Ungrouped) */
    @Override
    public void editGroupNote(String group) {
        String label = group == null ? I18n.t("scripts.ungrouped") : group;
        NoteDialog.show(primaryStage, I18n.t("note.header.group", label), groupNotes.get(group))
                .ifPresent(note -> {
                    groupNotes.set(group, note);
                    refreshScriptList();
                });
    }

    /** Asks first (unless turned off in Settings). A running script is stopped along the way. */
    @Override
    public void delete(ScriptEntry entry) {
        ScriptRun run = runs.get(entry.getId());
        boolean active = run != null && run.isActive();
        if (!settings.isConfirmDelete() || Dialogs.confirm(primaryStage,
                I18n.t("delete.header", entry.getName()),
                I18n.t(active ? "delete.contentRunning" : "delete.content"),
                I18n.t("script.delete"), true)) {
            restarting.remove(entry.getId());
            if (active) {
                run.stop();
            }
            repository.remove(entry);
            refreshScriptList();
        }
    }

    @Override
    public void openFolder(ScriptEntry entry) {
        File folder = new File(entry.getWorkingDir());
        if (folder.isDirectory()) {
            hostServices.showDocument(folder.toURI().toString());
        } else {
            Dialogs.message(primaryStage, I18n.t("folder.missing"), entry.getWorkingDir());
        }
    }

    @Override
    public void openLink(String url) {
        hostServices.showDocument(url);
    }

    @Override
    public void openSettings() {
        // The dialog previews visual changes live through applyVisualSettings; on Cancel the
        // saved settings are re-applied, which undoes the preview.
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
                String title = I18n.t("settings.restart.title");
                String content = I18n.t("settings.restart.content", picked.toString());
                try {
                    Dialogs.message(primaryStage, title, content);
                } finally {
                    I18n.setLanguage(current);
                }
            }
        }, () -> applyVisualSettings(settings));
    }

    @Override
    public void openHelp() {
        HelpDialog.show(primaryStage);
    }

    // =========================================================================
    // LINKED PROJECTS
    // =========================================================================

    /**
     * The user picks a project folder; its
     * eashell.json becomes a read-only group that live-reloads. If the folder has no
     * eashell.json yet, offers to create an empty one (with the $schema reference, so an AI
     * agent or an editor knows the format) - the usual first step before asking an agent to
     * fill it in.
     */
    @Override
    public void linkProject() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle(I18n.t("project.link.chooserTitle"));
        File dir = chooser.showDialog(primaryStage);
        if (dir == null) {
            return;
        }
        Path file = dir.toPath().resolve(ProjectFile.FILE_NAME).toAbsolutePath().normalize();

        if (linkedProjects.containsKey(file)) {
            Dialogs.message(primaryStage, I18n.t("project.alreadyLinked"), file.toString());
            return;
        }

        if (!Files.exists(file)) {
            if (!Dialogs.confirm(primaryStage, I18n.t("project.create.header"),
                    I18n.t("project.create.content", file.toString()), I18n.t("project.create.button"), false)) {
                return;
            }
            try {
                Files.writeString(file, starterProjectFile(dir.getName()), StandardCharsets.UTF_8);
            } catch (IOException e) {
                Dialogs.message(primaryStage, I18n.t("project.error.create"), String.valueOf(e.getMessage()));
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
     * Removes the group from the list and stops watching the file - the file itself is left
     * untouched. Scripts of that project that are still running stay listed until
     * they end.
     */
    @Override
    public void unlinkProject(Path file) {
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

    // =========================================================================
    // WINDOW
    // =========================================================================

    /**
     * Theme, console font size, line wrapping and animation. Used both for the saved settings
     * and for the Settings dialog's not-yet-saved live preview.
     */
    private void applyVisualSettings(AppSettings s) {
        StyleManager.setTheme(s.getTheme());
        root.getStyleClass().removeIf(c -> c.startsWith(Constants.CONSOLE_FONT_CLASS_PREFIX));
        root.getStyleClass().add(Constants.CONSOLE_FONT_CLASS_PREFIX + s.getConsoleFontSize());
        scriptPanel.setWrapText(s.isWrapConsoleText());
        scriptPanel.setAnimated(s.isAnimations() && !primaryStage.isIconified());
    }

    /**
     * Keyboard shortcuts. Ctrl+N and Ctrl+L live on the Add menu's items (ScriptListPanel), the
     * list's own keys too. Keep HelpContent.shortcuts() in sync.
     */
    private void registerShortcuts(Scene scene) {
        Map<KeyCombination, Runnable> keys = scene.getAccelerators();
        keys.put(new KeyCodeCombination(KeyCode.F, KeyCombination.SHORTCUT_DOWN), listPanel::focusSearch);
        keys.put(new KeyCodeCombination(KeyCode.COMMA, KeyCombination.SHORTCUT_DOWN), this::openSettings);
        keys.put(new KeyCodeCombination(KeyCode.F1), this::openHelp);
        // F5 starts and restarts, Shift+F5 stops - as in most editors.
        keys.put(new KeyCodeCombination(KeyCode.F5), () -> withSelected(this::restart));
        keys.put(new KeyCodeCombination(KeyCode.F5, KeyCombination.SHIFT_DOWN), () -> withSelected(entry -> {
            ScriptRun run = runs.get(entry.getId());
            if (run != null && run.isActive()) {
                toggle(entry);
            }
        }));
    }

    private void withSelected(Consumer<ScriptEntry> action) {
        ScriptEntry entry = findEntry(selectedId);
        if (entry != null) {
            action.accept(entry);
        }
    }

    /**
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
        settings.setListWidth(listPanel.getWidth());
        settingsRepository.save(settings);
    }

    /**
     * Rebuilds the list and keeps the selection: the same script if it is still there, else the
     * first one. Scripts that are running but no longer in any list (their project was
     * unlinked, or their entry was removed from eashell.json) stay listed until they end, or
     * there would be no way left to stop them.
     */
    private void refreshScriptList() {
        List<ScriptEntry> orphans = runs.values().stream()
                .filter(ScriptRun::isActive)
                .filter(run -> findEntry(run.getScriptId()) == null)
                .map(ScriptRun::getEntry)
                .toList();
        listPanel.refresh(repository.getAll(), new ArrayList<>(linkedProjects.values()), orphans,
                groupNotes.getAll(), runs);

        ScriptEntry selected = findEntry(selectedId);
        if (selected == null) {
            selected = orphans.stream().filter(e -> e.getId().equals(selectedId)).findFirst().orElse(null);
        }
        if (selected == null) {
            selected = findEntry(listPanel.firstScriptId());
        }
        if (selected == null) { // the filter hides them all, which isn't the same as having none
            selected = allEntries().findFirst().orElse(orphans.isEmpty() ? null : orphans.get(0));
        }
        if (selected != null) {
            select(selected);
        } else {
            selectedId = null;
            scriptPanel.show(null, null);
        }
    }

    private ScriptEntry findEntry(String id) {
        return allEntries().filter(entry -> entry.getId().equals(id)).findFirst().orElse(null);
    }

    private Stream<ScriptEntry> allEntries() {
        return Stream.concat(repository.getAll().stream(),
                linkedProjects.values().stream().flatMap(p -> p.scripts().stream()));
    }

    /**
     * Called when the user closes the window: stops all processes and shuts the pool down.
     */
    private void cleanup() {
        stopAll();
        clock.stop();

        if (projectWatcher != null) {
            projectWatcher.close();
        }

        executorService.shutdownNow();
        try {
            executorService.awaitTermination(Constants.EXECUTOR_SHUTDOWN_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
