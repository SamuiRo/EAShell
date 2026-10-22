package com.eashell.ui.components;

import com.eashell.model.GroupNotesRepository;
import com.eashell.model.ProjectFile.LinkedProject;
import com.eashell.model.ScriptEntry;
import com.eashell.util.Constants;
import com.eashell.util.I18n;
import com.eashell.util.StyleManager;
import javafx.event.Event;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.control.TitledPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * SCRIPT LIST PANEL (LEFT SIDE OF WINDOW)
 *
 * Responsible for displaying all saved scripts as a vertical list of cards.
 * Each script is represented by a separate ScriptCard.
 *
 * Structure:
 * ┌──────────────────────────────────────┐
 * │ 📋 SCRIPTS            [🔗 LINK PROJECT] │
 * ├──────────────────────────────────────┤
 * │ ▾ 🔗 Shop App (?) [▶ RUN GROUP] [UNLINK] │ <- linked project (eashell.json),
 * │   ⚠ problems in the file, if any    │    read-only cards (RUN only)
 * │   [ScriptCard] [ScriptCard]          │
 * │ ▾ Web (?) [▶ RUN GROUP]              │ <- the user's own groups; (?) = NoteBadge
 * │   [ScriptCard] ...                   │    (scrollable)
 * └──────────────────────────────────────┘
 */
public class ScriptListPanel extends VBox {
    // Container that holds all script cards
    private final VBox scriptListContainer;

    // Map for quick access to cards by the script's stable id (ScriptEntry.getId())
    // Used to update status (⚫/🟢) when script starts
    private final Map<String, ScriptCard> scriptCards;

    // Callbacks for handling user actions
    private final Consumer<ScriptEntry> onRun;         // Run script
    private final Consumer<ScriptEntry> onEdit;        // Edit script
    private final Consumer<ScriptEntry> onDelete;      // Delete script
    private final Consumer<List<ScriptEntry>> onRunGroup; // Run every (not-already-running) script in a group
    private final Runnable onLinkProject;              // "🔗 LINK PROJECT"
    private final Consumer<Path> onUnlinkProject;      // A linked group's "UNLINK"
    private final Consumer<ScriptEntry> onEditScriptNote; // A user script's (?) clicked
    private final Consumer<String> onEditGroupNote;    // A user group's (?) clicked; arg = ScriptEntry.group (null = Ungrouped)

    // Groups the user collapsed, so a rebuild (which a live reload of eashell.json triggers
    // whenever an agent edits it) doesn't pop them back open. Session-only, not persisted.
    private final Set<String> collapsedGroups = new HashSet<>();

    public ScriptListPanel(Consumer<ScriptEntry> onRun,
                           Consumer<ScriptEntry> onEdit,
                           Consumer<ScriptEntry> onDelete,
                           Consumer<List<ScriptEntry>> onRunGroup,
                           Runnable onLinkProject,
                           Consumer<Path> onUnlinkProject,
                           Consumer<ScriptEntry> onEditScriptNote,
                           Consumer<String> onEditGroupNote) {
        this.scriptCards = new HashMap<>();
        this.onRun = onRun;
        this.onEdit = onEdit;
        this.onDelete = onDelete;
        this.onRunGroup = onRunGroup;
        this.onLinkProject = onLinkProject;
        this.onUnlinkProject = onUnlinkProject;
        this.onEditScriptNote = onEditScriptNote;
        this.onEditGroupNote = onEditGroupNote;

        // Spacing between panel elements
        setSpacing(10);
        setPadding(new Insets(20));

        // Dark gradient panel background
        getStyleClass().add("side-panel");

        // === HEADER "📋 SCRIPTS" ===
        Label header = new Label(I18n.t("scripts.header")); // "📋 SCRIPTS"
        header.getStyleClass().add("panel-header"); // Purple glowing text

        Button linkBtn = StyleManager.createSmallButton(I18n.t("project.link"), StyleManager.BTN_NEUTRAL);
        linkBtn.setTooltip(new Tooltip(I18n.t("project.link.tooltip")));
        linkBtn.setOnAction(e -> onLinkProject.run());
        Region headerSpacer = new Region();
        HBox.setHgrow(headerSpacer, Priority.ALWAYS);
        HBox headerRow = new HBox(10, header, headerSpacer, linkBtn);
        headerRow.setAlignment(Pos.CENTER_LEFT);

        // === SCROLLABLE AREA ===
        // Allows scrolling the list if there are many scripts. Transparent background comes
        // from the .scroll-pane rule in app.css - ScrollPane carries that class by default.
        ScrollPane scrollPane = new ScrollPane();
        scrollPane.setFitToWidth(true); // Cards stretch to full width

        // === CARD CONTAINER ===
        scriptListContainer = new VBox(10); // 10px between cards
        scriptListContainer.setPadding(new Insets(10));
        scrollPane.setContent(scriptListContainer);

        // JavaFX derives the wheel step from content height, so it shrinks as the list
        // grows. Scale it back up to a fixed, comfortable speed.
        scriptListContainer.setOnScroll(e -> {
            double delta = e.getDeltaY() * Constants.SCROLL_SPEED_FACTOR;
            scrollPane.setVvalue(scrollPane.getVvalue() - delta / scriptListContainer.getHeight());
            // Without this, the event still bubbles to the ScrollPane's own skin handler,
            // which scrolls again - the effective speed was SCROLL_SPEED_FACTOR + 1.
            e.consume();
        });

        // ScrollPane stretches to full available height
        VBox.setVgrow(scrollPane, Priority.ALWAYS);

        // Add all elements: header, separator, scrollable area
        getChildren().addAll(headerRow, new Separator(), scrollPane);
    }

    /**
     * UPDATE SCRIPT LIST
     *
     * Called when:
     * - New script is added (+ NEW SCRIPT)
     * - Existing script is edited (✎ EDIT)
     * - Script is deleted (✖ DELETE)
     * - On application startup (loading from JSON file)
     *
     * - A linked project's eashell.json changed on disk (live reload)
     *
     * Clears old cards and creates new ones: first one section per linked project, then one
     * collapsible section per distinct ScriptEntry.getGroup() of the user's own scripts
     * (null -> "Ungrouped"). Grouping is a view-only concern - it doesn't touch the
     * repository or how scripts run.
     */
    public void refresh(List<ScriptEntry> entries, List<LinkedProject> projects,
                        Map<String, String> groupNotes) {
        // Remove all old cards
        scriptListContainer.getChildren().clear();
        scriptCards.clear();

        for (LinkedProject project : projects) {
            scriptListContainer.getChildren().add(createProjectPane(project));
        }

        // If no scripts at all - show hint
        if (entries.isEmpty()) {
            if (projects.isEmpty()) {
                showEmptyMessage();
            }
            return;
        }

        // Grouped by the stored group key (null -> ""), not the translated "Ungrouped" label,
        // so notes and collapse state don't depend on the UI language; sorted by what's shown.
        Map<String, List<ScriptEntry>> byGroup = entries.stream()
                .collect(Collectors.groupingBy(
                        e -> GroupNotesRepository.keyFor(e.getGroup()),
                        LinkedHashMap::new, Collectors.toList()));

        byGroup.keySet().stream()
                .sorted(Comparator.comparing(this::groupLabel))
                .forEach(key -> scriptListContainer.getChildren().add(
                        createGroupPane(key, byGroup.get(key), groupNotes.get(key))));
    }

    private String groupLabel(String groupKey) {
        return groupKey.equals(GroupNotesRepository.UNGROUPED_KEY) ? I18n.t("scripts.ungrouped") : groupKey;
    }

    private TitledPane createGroupPane(String groupKey, List<ScriptEntry> groupEntries, String note) {
        TitledPane pane = new TitledPane("", createCardsBox(groupEntries));
        String group = groupKey.equals(GroupNotesRepository.UNGROUPED_KEY) ? null : groupKey;
        NoteBadge badge = new NoteBadge(note, () -> onEditGroupNote.accept(group));
        pane.setGraphic(createGroupHeader(groupLabel(groupKey), badge, groupEntries));
        rememberExpansion(pane, "group:" + groupKey);
        return pane;
    }

    /**
     * A linked project: its eashell.json's scripts as read-only cards, any problems found
     * in the file above them, and UNLINK in the header. The file path is in the tooltip.
     */
    private TitledPane createProjectPane(LinkedProject project) {
        VBox content = new VBox(8);
        for (String problem : project.problems()) {
            Label problemLabel = new Label("⚠ " + problem);
            problemLabel.getStyleClass().add("project-problem");
            problemLabel.setWrapText(true);
            content.getChildren().add(problemLabel);
        }
        if (project.scripts().isEmpty() && project.problems().isEmpty()) {
            Label emptyLabel = new Label(I18n.t("project.empty"));
            emptyLabel.getStyleClass().add("project-problem");
            emptyLabel.setWrapText(true);
            content.getChildren().add(emptyLabel);
        }
        content.getChildren().add(createCardsBox(project.scripts()));

        // Read-only: the note comes from eashell.json, so no badge at all without one.
        NoteBadge badge = project.note() == null ? null : new NoteBadge(project.note(), null);
        HBox header = createGroupHeader(I18n.t("project.groupPrefix") + project.group(), badge, project.scripts());
        Button unlinkBtn = StyleManager.createSmallButton(I18n.t("project.unlink"), StyleManager.BTN_NEUTRAL);
        unlinkBtn.setOnAction(e -> onUnlinkProject.accept(project.file()));
        unlinkBtn.setOnMouseClicked(Event::consume);
        header.getChildren().add(unlinkBtn);

        TitledPane pane = new TitledPane("", content);
        pane.setGraphic(header);
        pane.setTooltip(new Tooltip(project.file().toString()));
        rememberExpansion(pane, "project:" + project.file());
        return pane;
    }

    private void rememberExpansion(TitledPane pane, String key) {
        pane.setExpanded(!collapsedGroups.contains(key));
        pane.expandedProperty().addListener((obs, was, isExpanded) -> {
            if (isExpanded) {
                collapsedGroups.remove(key);
            } else {
                collapsedGroups.add(key);
            }
        });
    }

    private VBox createCardsBox(List<ScriptEntry> groupEntries) {
        VBox cardsBox = new VBox(10);
        cardsBox.setPadding(new Insets(5, 0, 0, 0));

        for (ScriptEntry entry : groupEntries) {
            ScriptCard card = new ScriptCard(entry, onRun, onEdit, onDelete, onEditScriptNote);

            // Save card in map for quick access, keyed by the stable id (not the display
            // name, which is neither unique nor stable across edits)
            scriptCards.put(entry.getId(), card);

            cardsBox.getChildren().add(card);
        }
        return cardsBox;
    }

    /**
     * Group header: name + a button that runs every not-already-running script in the group.
     * Filtering already-running entries out is MainWindow's job (it owns runningProcesses) -
     * onRunGroup is a separate callback from onRun specifically so it can do that silently,
     * instead of the per-card RUN button's blocking "already running" warning firing once per
     * already-running script in the group.
     */
    private HBox createGroupHeader(String groupName, NoteBadge badge, List<ScriptEntry> groupEntries) {
        Label nameLabel = new Label(groupName);
        nameLabel.getStyleClass().add("group-header-label");

        Button runGroupBtn = StyleManager.createSmallButton(I18n.t("scripts.runGroup"), StyleManager.BTN_ACCENT);
        runGroupBtn.setOnAction(e -> onRunGroup.accept(groupEntries));
        // Without this, clicking the button also toggles the TitledPane's expand/collapse.
        runGroupBtn.setOnMouseClicked(Event::consume);

        HBox headerBox = new HBox(10, nameLabel);
        if (badge != null) {
            headerBox.getChildren().add(badge);
        }
        headerBox.getChildren().add(runGroupBtn);
        headerBox.setAlignment(Pos.CENTER_LEFT);
        return headerBox;
    }

    /**
     * MESSAGE WHEN NO SCRIPTS
     *
     * Displayed when user hasn't added any scripts yet.
     * Hints to click "NEW SCRIPT" to get started.
     */
    private void showEmptyMessage() {
        Label emptyLabel = new Label(I18n.t("scripts.empty"));
        emptyLabel.getStyleClass().add("empty-list-label"); // Gray centered text
        emptyLabel.setAlignment(Pos.CENTER);
        scriptListContainer.getChildren().add(emptyLabel);
    }

    /**
     * UPDATE SCRIPT STATUS
     *
     * Changes status indicator (⚫/🟢) on card when:
     * - Script starts (running = true) -> 🟢 green with glow
     * - Script stops (running = false) -> ⚫ gray
     *
     * @param scriptId - stable script id
     * @param running - whether script is running
     */
    public void updateScriptStatus(String scriptId, boolean running) {
        // Find card by script id
        ScriptCard card = scriptCards.get(scriptId);

        if (card != null) {
            if (running) {
                // Set status to "running" (🟢)
                StyleManager.setRunningStatus(card.getStatusLabel());
            } else {
                // Set status to "stopped" (⚫)
                StyleManager.setStoppedStatus(card.getStatusLabel());
            }
        }
    }

    /**
     * Marks a card as queued (🟡) - submitted to the executor but not yet actually running,
     * because the bounded thread pool is full. Distinct from "running" so the card doesn't
     * claim to be doing work it hasn't started yet.
     *
     * @param scriptId - stable script id
     */
    public void updateScriptQueuedStatus(String scriptId) {
        ScriptCard card = scriptCards.get(scriptId);
        if (card != null) {
            StyleManager.setQueuedStatus(card.getStatusLabel());
        }
    }

    /**
     * GET ALL STATUS INDICATORS
     *
     * Returns map: script_id -> status_indicator
     * Used in handleStopAll() for bulk status updates.
     *
     * @return map with status indicators of all scripts
     */
    public Map<String, Label> getStatusLabels() {
        Map<String, Label> labels = new HashMap<>();

        // Extract status indicator from each card
        scriptCards.forEach((id, card) -> labels.put(id, card.getStatusLabel()));

        return labels;
    }
}