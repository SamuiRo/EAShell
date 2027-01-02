package com.eashell.ui.components;

import com.eashell.model.GroupNotesRepository;
import com.eashell.model.ProjectFile.LinkedProject;
import com.eashell.model.ScriptEntry;
import com.eashell.service.RunState;
import com.eashell.service.ScriptRun;
import com.eashell.util.Constants;
import com.eashell.util.I18n;
import javafx.application.Platform;
import javafx.event.Event;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.SnapshotParameters;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ScrollBar;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.TitledPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.input.DataFormat;
import javafx.scene.input.Dragboard;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.ScrollEvent;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * SCRIPT LIST (LEFT SIDE OF THE WINDOW) - also the navigation: the selected script is shown
 * on the right.
 *
 * ┌──────────────────────────────────┐
 * │ [ Find                 ] [+ ▾]   │ <- new script / link project
 * ├──────────────────────────────────┤
 * │ ▾ Shop App (link) (note)     [▶] │ <- linked project (eashell.json), read-only
 * │   Problems in the file, if any   │
 * │   ◉ API server          4:05 [■] │ <- ScriptRow
 * │   · Web                      [▶] │
 * │ ▾ Services                   [▶] │ <- the user's own group
 * │   ...                            │
 * ├──────────────────────────────────┤
 * │ ◉ 2 running  Stop all     [⚙][?] │ <- the left part only while something runs
 * └──────────────────────────────────┘
 *
 * Keyboard: arrows select, Alt+arrows move the script within its group, Enter starts or stops,
 * F2 edits, Delete deletes; typing in the field filters, Down goes from it to the list.
 *
 * The user's own scripts can be dragged to another place or group. Not while the list is
 * filtered: between two rows there may be others that aren't shown.
 */
public class ScriptListPanel extends VBox {

    /** Everything that isn't about a single script. */
    public interface Actions extends ScriptRow.Actions {
        void newScript();

        void linkProject();

        void unlinkProject(Path file);

        void runGroup(List<ScriptEntry> entries);

        void editGroupNote(String group);

        /**
         * @param group  ScriptEntry.group as stored (null = Ungrouped)
         * @param before the script to put it in front of, or null for the end of the group
         */
        void move(ScriptEntry entry, String group, ScriptEntry before);

        void stopAll();

        void openSettings();

        void openHelp();
    }

    private static final DataFormat DRAGGED_SCRIPT = new DataFormat("application/x-eashell-script");

    /** One group of the user's own scripts as it is shown. group is null for Ungrouped. */
    private record OwnGroup(String group, TitledPane pane, List<ScriptRow> rows) {}

    /** Where a dragged script would land, and where that is drawn (content's coordinates). */
    private record Drop(String group, ScriptEntry before, double y) {}

    private final Actions actions;
    private final VBox content = new VBox();
    private final ScrollPane scrollPane = new ScrollPane(content);
    private final TextField searchField = new TextField();
    private final ToggleButton activeFilter = new ToggleButton();
    private final HBox runningBox;
    private final Map<String, ScriptRow> rows = new LinkedHashMap<>(); // visible rows, in display order
    private final List<OwnGroup> ownGroups = new ArrayList<>(); // where scripts can be dropped
    private final Region dropLine = new Region();
    private String draggedId;
    private String selectedId;

    // What refresh() was given last, so that filtering can rebuild without asking again.
    private List<ScriptEntry> entries = List.of();
    private List<LinkedProject> projects = List.of();
    private List<ScriptEntry> orphans = List.of();
    private Map<String, String> groupNotes = Map.of();
    private Map<String, ScriptRun> runs = Map.of();

    // Groups the user collapsed, so a rebuild (which a live reload of eashell.json triggers
    // whenever an agent edits it) doesn't pop them back open. Session-only, not persisted.
    private final Set<String> collapsedGroups = new HashSet<>();

    public ScriptListPanel(Actions actions) {
        this.actions = actions;
        getStyleClass().add("list-panel");

        // === FIND + ADD ===
        searchField.setPromptText(I18n.t("list.search"));
        searchField.getStyleClass().add("search-field");
        searchField.textProperty().addListener((obs, old, text) -> rebuild());
        searchField.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.ESCAPE && !searchField.getText().isEmpty()) {
                searchField.clear();
                e.consume();
            } else if (e.getCode() == KeyCode.DOWN) {
                scrollPane.requestFocus();
                if (!rows.containsKey(selectedId)) {
                    move(1);
                }
                e.consume();
            }
        });
        StackPane search = new StackPane(searchField, Icons.SEARCH.create());
        search.getStyleClass().add("search");
        StackPane.setAlignment(search.getChildren().get(1), Pos.CENTER_LEFT);
        StackPane.setMargin(search.getChildren().get(1), new Insets(0, 0, 0, 10));
        HBox.setHgrow(search, Priority.ALWAYS);

        MenuItem newScript = ScriptRow.item("list.newScript", actions::newScript);
        newScript.setAccelerator(new KeyCodeCombination(KeyCode.N, KeyCombination.SHORTCUT_DOWN));
        MenuItem link = ScriptRow.item("list.linkProject", actions::linkProject);
        link.setAccelerator(new KeyCodeCombination(KeyCode.L, KeyCombination.SHORTCUT_DOWN));
        MenuButton add = new MenuButton(I18n.t("list.add"), Icons.PLUS.create(), newScript, link);
        add.getStyleClass().add("add-button");
        add.setMinWidth(USE_PREF_SIZE);
        HBox top = new HBox(8, search, add);
        top.getStyleClass().add("list-top");
        top.setAlignment(Pos.CENTER_LEFT);

        // === LIST ===
        content.getStyleClass().add("list-content");
        content.setMinWidth(0);
        StackPane list = createScroller();
        VBox.setVgrow(list, Priority.ALWAYS);
        scrollPane.addEventFilter(KeyEvent.KEY_PRESSED, this::onKey);
        dropLine.getStyleClass().add("drop-line");
        dropLine.setManaged(false);
        dropLine.setMouseTransparent(true);
        dropLine.setViewOrder(-1);
        enableDropping();

        // === FOOTER ===
        Region pearl = new Region();
        pearl.getStyleClass().add("mark-pearl");
        activeFilter.setGraphic(pearl);
        activeFilter.getStyleClass().add("running-toggle");
        activeFilter.setTooltip(new Tooltip(I18n.t("list.onlyActive")));
        activeFilter.selectedProperty().addListener((obs, was, is) -> rebuild());
        Button stopAll = new Button(I18n.t("list.stopAll"));
        stopAll.getStyleClass().add("text-button");
        stopAll.setMinWidth(USE_PREF_SIZE);
        stopAll.setOnAction(e -> actions.stopAll());
        runningBox = new HBox(4, activeFilter, stopAll);
        runningBox.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(runningBox, Priority.ALWAYS);
        HBox footer = new HBox(4, runningBox,
                Icons.SETTINGS.button(I18n.t("list.settings"), actions::openSettings),
                Icons.HELP.button(I18n.t("list.help"), actions::openHelp));
        footer.getStyleClass().add("list-footer");
        footer.setAlignment(Pos.CENTER_LEFT);

        getChildren().addAll(top, list, footer);
        updateCounter();
    }

    // The built-in scroll bar takes its own column, which would cut the selected row off from
    // the script panel. This one floats over the list instead.
    private StackPane createScroller() {
        scrollPane.setFitToWidth(true);
        scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scrollPane.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scrollPane.getStyleClass().add("list-scroll");

        ScrollBar bar = new ScrollBar();
        bar.setOrientation(Orientation.VERTICAL);
        bar.setMin(0);
        bar.setMax(1);
        bar.getStyleClass().add("floating-bar");
        bar.valueProperty().bindBidirectional(scrollPane.vvalueProperty());
        Runnable measure = () -> {
            double viewport = scrollPane.getViewportBounds().getHeight();
            double height = content.getHeight();
            bar.setVisible(height > viewport + 1);
            bar.setVisibleAmount(height <= 0 ? 1 : Math.min(1, viewport / height));
        };
        scrollPane.viewportBoundsProperty().addListener((obs, o, n) -> measure.run());
        content.heightProperty().addListener((obs, o, n) -> measure.run());

        // JavaFX derives the wheel step from content height, so it shrinks as the list grows.
        content.addEventHandler(ScrollEvent.SCROLL, e -> {
            double hidden = content.getHeight() - scrollPane.getViewportBounds().getHeight();
            if (hidden > 0) {
                scrollPane.setVvalue(scrollPane.getVvalue() - e.getDeltaY() * Constants.SCROLL_STEP / hidden);
            }
            e.consume(); // or the ScrollPane's own handler scrolls again
        });

        StackPane box = new StackPane(scrollPane, bar);
        StackPane.setAlignment(bar, Pos.CENTER_RIGHT);
        bar.setMaxWidth(USE_PREF_SIZE);
        return box;
    }

    // =========================================================================
    // CONTENT
    // =========================================================================

    /**
     * Rebuilds the list: first scripts that are still running but are in no list any more, then
     * one section per linked project, then one per distinct ScriptEntry.getGroup() of the
     * user's own scripts. Grouping is a view-only concern.
     */
    public void refresh(List<ScriptEntry> entries, List<LinkedProject> projects, List<ScriptEntry> orphans,
                        Map<String, String> groupNotes, Map<String, ScriptRun> runs) {
        this.entries = entries;
        this.projects = projects;
        this.orphans = orphans;
        this.groupNotes = groupNotes;
        this.runs = runs;
        rebuild();
    }

    private void rebuild() {
        updateCounter(); // first: it may switch the filter off, which rebuilds the list by itself
        content.getChildren().clear();
        rows.clear();
        ownGroups.clear();

        if (!orphans.isEmpty()) {
            addSection("orphans", I18n.t("list.removed"), null, null, orphans, List.of(), null);
        }
        for (LinkedProject project : projects) {
            List<String> messages = new ArrayList<>(project.problems());
            if (project.scripts().isEmpty() && messages.isEmpty()) {
                messages.add(I18n.t("project.empty"));
            }
            NoteBadge badge = project.note() == null ? null : new NoteBadge(project.note(), null);
            addSection("project:" + project.file(), project.group(), project.file(), badge,
                    project.scripts(), messages, null);
        }

        // Grouped by the stored group key (null -> ""), not the translated "Ungrouped" label,
        // so notes and collapse state don't depend on the UI language; sorted by what's shown.
        Map<String, List<ScriptEntry>> byGroup = entries.stream()
                .collect(Collectors.groupingBy(
                        e -> GroupNotesRepository.keyFor(e.getGroup()),
                        LinkedHashMap::new, Collectors.toList()));
        byGroup.keySet().stream()
                .sorted(Comparator.comparing(this::groupLabel))
                .forEach(key -> {
                    String group = key.equals(GroupNotesRepository.UNGROUPED_KEY) ? null : key;
                    NoteBadge badge = new NoteBadge(groupNotes.get(key), () -> actions.editGroupNote(group));
                    addSection("group:" + key, groupLabel(key), null, badge, byGroup.get(key), List.of(), group);
                });

        if (rows.isEmpty() && isFiltered()) {
            Label nothing = new Label(activeFilter.isSelected()
                    ? I18n.t("list.nothingActive") : I18n.t("list.nothingFound", searchField.getText().strip()));
            nothing.getStyleClass().add("list-message");
            nothing.setWrapText(true);
            content.getChildren().add(nothing);
        }
    }

    private String groupLabel(String groupKey) {
        return groupKey.equals(GroupNotesRepository.UNGROUPED_KEY) ? I18n.t("scripts.ungrouped") : groupKey;
    }

    private boolean isFiltered() {
        return activeFilter.isSelected() || !searchField.getText().isBlank();
    }

    private boolean matches(ScriptEntry entry, String groupName) {
        ScriptRun run = runs.get(entry.getId());
        if (activeFilter.isSelected() && (run == null || !run.isActive())) {
            return false;
        }
        String query = searchField.getText().strip().toLowerCase(Locale.ROOT);
        return query.isEmpty() || (entry.getName() + "\n" + groupName + "\n" + String.join("\n", entry.getCommands()))
                .toLowerCase(Locale.ROOT).contains(query);
    }

    /**
     * @param project the linked file, or null for the user's own group
     * @param badge   the group's note, or null for none
     */
    private void addSection(String key, String name, Path project, NoteBadge badge, List<ScriptEntry> all,
                            List<String> messages, String group) {
        List<ScriptEntry> shown = all.stream().filter(e -> matches(e, name)).toList();
        if (shown.isEmpty() && isFiltered()) {
            return;
        }
        VBox body = new VBox();
        body.getStyleClass().add("group-body");
        body.setMinWidth(0); // long names are cut, never the buttons after them
        for (String message : messages) {
            Label label = new Label(message);
            label.getStyleClass().add("group-message");
            label.setWrapText(true);
            body.getChildren().add(label);
        }
        boolean own = key.startsWith("group:");
        List<ScriptRow> shownRows = new ArrayList<>();
        for (ScriptEntry entry : shown) {
            ScriptRow row = new ScriptRow(entry, runs.get(entry.getId()), actions);
            row.setSelected(entry.getId().equals(selectedId));
            rows.put(entry.getId(), row);
            body.getChildren().add(row);
            shownRows.add(row);
            if (own && !isFiltered()) {
                enableDragging(row);
            }
        }

        // === HEADER: name, where it comes from, note ... run all, unlink ===
        Label nameLabel = new Label(name);
        nameLabel.getStyleClass().add("group-name");
        nameLabel.setMinWidth(0);
        HBox header = new HBox(6, nameLabel);
        header.setAlignment(Pos.CENTER_LEFT);
        if (project != null) {
            StackPane linkIcon = new StackPane(Icons.LINK.create());
            linkIcon.getStyleClass().add("group-link");
            Tooltip.install(linkIcon, new Tooltip(project.toString()));
            header.getChildren().add(linkIcon);
        }
        if (badge != null) {
            header.getChildren().add(badge);
        }
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        header.getChildren().add(spacer);

        if (!key.equals("orphans") && all.size() > 1) {
            Button runAll = Icons.PLAY.button(I18n.t("list.runGroup"), () -> actions.runGroup(all));
            runAll.getStyleClass().addAll("group-button", "run-toggle");
            runAll.setOnMouseClicked(Event::consume); // or the click also folds the group
            header.getChildren().add(runAll);
        }

        TitledPane pane = new TitledPane("", body);
        pane.getStyleClass().add("group");
        pane.setGraphic(header);
        pane.setAnimated(false);
        pane.setMinWidth(0);
        pane.setFocusTraversable(false);
        header.prefWidthProperty().bind(pane.widthProperty().subtract(40));
        if (project != null || badge != null) {
            ContextMenu menu = new ContextMenu();
            if (project != null) {
                menu.getItems().add(ScriptRow.item("project.unlink", () -> actions.unlinkProject(project)));
            } else {
                menu.getItems().add(ScriptRow.item("group.editNote", () -> actions.editGroupNote(group)));
            }
            if (project != null) {
                // Right click alone would hide the only way to unlink.
                Button more = Icons.MORE.button(I18n.t("list.more"), () -> { });
                more.getStyleClass().add("group-button");
                more.setOnMouseClicked(Event::consume);
                more.setOnAction(e -> {
                    Bounds b = more.localToScreen(more.getBoundsInLocal());
                    menu.show(more, b.getMinX(), b.getMaxY() + 2);
                });
                header.getChildren().add(Math.max(1, header.getChildren().indexOf(spacer) + 1), more);
            }
            header.setOnContextMenuRequested(e -> {
                menu.show(header, e.getScreenX(), e.getScreenY());
                e.consume();
            });
        }
        pane.setExpanded(isFiltered() || !collapsedGroups.contains(key));
        pane.expandedProperty().addListener((obs, was, isExpanded) -> {
            if (isExpanded) {
                collapsedGroups.remove(key);
            } else {
                collapsedGroups.add(key);
            }
        });
        content.getChildren().add(pane);
        if (own) {
            ownGroups.add(new OwnGroup(group, pane, shownRows));
        }
    }

    // =========================================================================
    // DRAGGING
    // =========================================================================

    private void enableDragging(ScriptRow row) {
        row.setOnDragDetected(e -> {
            if (e.getButton() != MouseButton.PRIMARY) {
                return;
            }
            draggedId = row.getEntry().getId();
            Dragboard board = row.startDragAndDrop(TransferMode.MOVE);
            SnapshotParameters transparent = new SnapshotParameters();
            transparent.setFill(Color.TRANSPARENT);
            board.setDragView(row.snapshot(transparent, null), e.getX(), e.getY());
            board.setContent(Map.of(DRAGGED_SCRIPT, draggedId));
            row.setDragged(true);
            e.consume();
        });
        row.setOnDragDone(e -> {
            draggedId = null;
            row.setDragged(false);
            content.getChildren().remove(dropLine);
            e.consume();
        });
    }

    // On the whole list, not on each row: a rebuild during the drag (eashell.json was changed)
    // replaces the rows, and the gaps between groups have to count too.
    private void enableDropping() {
        content.setOnDragOver(e -> {
            Drop drop = draggedId == null ? null : dropAt(e.getY());
            if (drop == null) {
                content.getChildren().remove(dropLine);
            } else {
                e.acceptTransferModes(TransferMode.MOVE);
                if (!content.getChildren().contains(dropLine)) {
                    content.getChildren().add(dropLine);
                }
                dropLine.resizeRelocate(Constants.DROP_LINE_INSET, drop.y() - Constants.DROP_LINE_HEIGHT / 2,
                        content.getWidth() - 2 * Constants.DROP_LINE_INSET, Constants.DROP_LINE_HEIGHT);
            }
            scrollNearEdge(content.localToScene(0, e.getY()).getY());
            e.consume();
        });
        content.setOnDragExited(e -> content.getChildren().remove(dropLine));
        content.setOnDragDropped(e -> {
            Drop drop = draggedId == null ? null : dropAt(e.getY());
            ScriptRow row = rows.get(draggedId);
            boolean possible = drop != null && row != null;
            e.setDropCompleted(possible);
            e.consume();
            if (possible) {
                // After the drag is over: moving rebuilds the list, and with it the dragged row.
                Platform.runLater(() -> moveTo(row.getEntry(), drop.group(), drop.before()));
            }
        });
    }

    /** @return null where nothing can be dropped: on linked projects, and while filtering */
    private Drop dropAt(double y) {
        if (isFiltered()) {
            return null;
        }
        OwnGroup target = null;
        for (OwnGroup candidate : ownGroups) {
            if (candidate.pane().getBoundsInParent().getMinY() <= y) {
                target = candidate;
            }
        }
        if (target == null) {
            return null;
        }
        if (!target.pane().isExpanded()) { // to the end of what can't be seen
            return new Drop(target.group(), null, target.pane().getBoundsInParent().getMaxY());
        }
        double bottom = 0;
        for (ScriptRow row : target.rows()) {
            Bounds b = content.sceneToLocal(row.localToScene(row.getLayoutBounds()));
            if (y < b.getCenterY()) {
                return new Drop(target.group(), row.getEntry(), b.getMinY());
            }
            bottom = b.getMaxY();
        }
        return new Drop(target.group(), null, bottom);
    }

    // The system sends "drag over" all the time, also while the mouse rests.
    private void scrollNearEdge(double sceneY) {
        double hidden = content.getHeight() - scrollPane.getViewportBounds().getHeight();
        if (hidden <= 0) {
            return;
        }
        double y = scrollPane.sceneToLocal(0, sceneY).getY();
        double step = y < Constants.DRAG_SCROLL_ZONE ? -Constants.DRAG_SCROLL_STEP
                : y > scrollPane.getHeight() - Constants.DRAG_SCROLL_ZONE ? Constants.DRAG_SCROLL_STEP : 0;
        scrollPane.setVvalue(Math.max(0, Math.min(1, scrollPane.getVvalue() + step / hidden)));
    }

    private void moveTo(ScriptEntry entry, String group, ScriptEntry before) {
        double scrolled = scrollPane.getVvalue();
        OwnGroup from = groupOf(entry);
        if (from != null && Objects.equals(from.group(), group)) {
            List<ScriptEntry> order = from.rows().stream().map(ScriptRow::getEntry).toList();
            int next = order.indexOf(entry) + 1;
            if (entry.equals(before) || Objects.equals(before, next < order.size() ? order.get(next) : null)) {
                return; // it is there already
            }
        }
        actions.move(entry, group, before);
        focusList(); // whatever had the focus may be gone now; without this the search field gets it
        scrollPane.layout();
        scrollPane.setVvalue(scrolled);
    }

    private OwnGroup groupOf(ScriptEntry entry) {
        return ownGroups.stream()
                .filter(g -> g.rows().stream().anyMatch(row -> row.getEntry().equals(entry)))
                .findFirst().orElse(null);
    }

    /** Alt+Up / Alt+Down. Stays within the group. */
    private void shift(ScriptRow row, int step) {
        OwnGroup group = row == null || isFiltered() ? null : groupOf(row.getEntry());
        if (group == null) {
            return;
        }
        int to = group.rows().indexOf(row) + step;
        if (to < 0 || to >= group.rows().size()) {
            return;
        }
        int before = step < 0 ? to : to + 1;
        moveTo(row.getEntry(), group.group(), before < group.rows().size() ? group.rows().get(before).getEntry() : null);
        scrollPane.layout();
        reveal(rows.get(row.getEntry().getId()));
    }

    // =========================================================================
    // SELECTION AND KEYBOARD
    // =========================================================================

    /** Marks a row as the one shown on the right. Doesn't call back. */
    public void setSelected(String scriptId) {
        selectedId = scriptId;
        rows.forEach((id, row) -> row.setSelected(id.equals(scriptId)));
    }

    public String firstScriptId() {
        return rows.isEmpty() ? null : rows.keySet().iterator().next();
    }

    public void focusSearch() {
        searchField.requestFocus();
        searchField.selectAll();
    }

    public void focusList() {
        scrollPane.requestFocus();
    }

    private void onKey(KeyEvent e) {
        ScriptRow row = rows.get(selectedId);
        switch (e.getCode()) {
            case UP, DOWN -> {
                int step = e.getCode() == KeyCode.UP ? -1 : 1;
                if (e.isAltDown()) {
                    shift(row, step);
                } else {
                    move(step);
                }
            }
            case ENTER -> {
                if (row != null) {
                    actions.toggle(row.getEntry());
                }
            }
            case F2 -> {
                if (row != null && !row.getEntry().isLinked()) {
                    actions.edit(row.getEntry());
                }
            }
            case DELETE -> {
                if (row != null && !row.getEntry().isLinked()) {
                    actions.delete(row.getEntry());
                }
            }
            default -> {
                return;
            }
        }
        e.consume();
    }

    private void move(int step) {
        List<ScriptRow> visible = rows.values().stream().filter(ScriptListPanel::isUnfolded).toList();
        if (visible.isEmpty()) {
            return;
        }
        int current = visible.indexOf(rows.get(selectedId));
        int next = current < 0 ? 0 : Math.max(0, Math.min(visible.size() - 1, current + step));
        actions.select(visible.get(next).getEntry());
        reveal(visible.get(next));
    }

    private static boolean isUnfolded(ScriptRow row) {
        for (Node n = row; n != null; n = n.getParent()) {
            if (n instanceof TitledPane pane) {
                return pane.isExpanded();
            }
        }
        return true;
    }

    private void reveal(ScriptRow row) {
        double viewport = scrollPane.getViewportBounds().getHeight();
        double hidden = content.getHeight() - viewport;
        if (hidden <= 0) {
            return;
        }
        Bounds b = content.sceneToLocal(row.localToScene(row.getLayoutBounds()));
        double top = scrollPane.getVvalue() * hidden;
        if (b.getMinY() - 36 < top) {
            scrollPane.setVvalue((b.getMinY() - 36) / hidden);
        } else if (b.getMaxY() + 12 > top + viewport) {
            scrollPane.setVvalue((b.getMaxY() + 12 - viewport) / hidden);
        }
    }

    // =========================================================================
    // RUNS
    // =========================================================================

    public void updateRun(ScriptRun run) {
        ScriptRow row = rows.get(run.getScriptId());
        if (row != null) {
            row.update(run);
        }
        updateCounter();
        if (activeFilter.isSelected() && (row != null) != run.isActive()) {
            rebuild(); // "only what is running" has to stay true while scripts start and end
        }
    }

    public void tick() {
        rows.values().forEach(ScriptRow::tick);
    }

    private void updateCounter() {
        long waiting = runs.values().stream().filter(r -> r.getState() == RunState.WAITING).count();
        long running = runs.values().stream().filter(ScriptRun::isActive).count() - waiting;
        runningBox.getChildren().forEach(node -> node.setVisible(running + waiting > 0));
        activeFilter.setText(waiting == 0
                ? I18n.t("list.running", String.valueOf(running))
                : I18n.t("list.runningAndWaiting", String.valueOf(running), String.valueOf(waiting)));
        if (running + waiting == 0 && activeFilter.isSelected()) {
            activeFilter.setSelected(false); // nothing left to filter by; rebuilds the list
        }
    }
}
