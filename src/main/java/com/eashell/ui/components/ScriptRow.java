package com.eashell.ui.components;

import com.eashell.model.ScriptEntry;
import com.eashell.service.RunState;
import com.eashell.service.ScriptRun;
import com.eashell.util.I18n;
import com.eashell.util.RunText;
import javafx.css.PseudoClass;
import javafx.event.Event;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.shape.SVGPath;

import java.util.Locale;

/**
 * ONE SCRIPT IN THE LIST
 *
 *   ◉  Web                       4:05  ■     running: current command, time, stop
 *      npm run dev
 *   ✕  Tests                           ▶     failed: why, run again
 *      Exit code 1
 *   ·  Build site                      ▶     idle: its commands, run
 *      npm install; npm run build
 *
 * The selected row is a cut in the list's edge: it has the script panel's surface and runs
 * into it with curved shoulders, so the two read as one sheet.
 */
public class ScriptRow extends HBox {
    private static final PseudoClass SELECTED = PseudoClass.getPseudoClass("selected");
    private static final PseudoClass FAILED = PseudoClass.getPseudoClass("failed");
    private static final PseudoClass ACTIVE = PseudoClass.getPseudoClass("active");
    private static final PseudoClass DRAGGED = PseudoClass.getPseudoClass("dragged");
    private static final double CORNER = 9;

    /** What a row can ask for. */
    public interface Actions {
        void select(ScriptEntry entry);

        void toggle(ScriptEntry entry);

        void edit(ScriptEntry entry);

        void editNote(ScriptEntry entry);

        void openFolder(ScriptEntry entry);

        void delete(ScriptEntry entry);
    }

    private final ScriptEntry entry;
    private final StateMark mark = new StateMark();
    private final Label second = new Label();
    private final Label time = new Label();
    private final Button toggle;
    private final SVGPath sheet = new SVGPath();
    private ScriptRun run;

    public ScriptRow(ScriptEntry entry, ScriptRun run, Actions actions) {
        this.entry = entry;
        getStyleClass().add("script-row");
        setAlignment(Pos.CENTER_LEFT);
        setSpacing(10);
        setPadding(new Insets(0, 10, 0, 14));
        setMinWidth(0);

        sheet.getStyleClass().add("script-row-sheet");
        sheet.setManaged(false);
        sheet.setVisible(false);

        Label name = new Label(entry.getName());
        name.getStyleClass().add("script-row-name");
        second.getStyleClass().add("script-row-second");
        name.setMinWidth(0);
        second.setMinWidth(0);
        VBox texts = new VBox(1, name, second);
        texts.setAlignment(Pos.CENTER_LEFT);
        texts.setMinWidth(0);
        HBox.setHgrow(texts, Priority.ALWAYS);

        time.getStyleClass().add("script-row-time");
        time.setMinWidth(USE_PREF_SIZE);
        toggle = Icons.PLAY.button(I18n.t("script.run"), () -> actions.toggle(entry));
        toggle.getStyleClass().add("run-toggle");
        toggle.setOnDragDetected(Event::consume); // a press that slips a little is still a press
        toggle.setFocusTraversable(false); // the list itself has the focus: arrows and Enter
        getChildren().addAll(sheet, mark, texts, time, toggle);

        setOnMousePressed(e -> actions.select(entry));
        setOnMouseClicked(e -> {
            if (e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 2 && !isActive()) {
                actions.toggle(entry);
            }
        });
        setAccessibleText(entry.getName());

        ContextMenu menu = new ContextMenu();
        setOnContextMenuRequested(e -> {
            menu.getItems().setAll(
                    item(isActive() ? "script.stop" : "script.run", () -> actions.toggle(entry)),
                    item("script.openFolder", () -> actions.openFolder(entry)));
            if (!entry.isLinked()) {
                menu.getItems().addAll(
                        item("script.edit", () -> actions.edit(entry)),
                        item("script.editNote", () -> actions.editNote(entry)),
                        item("script.delete", () -> actions.delete(entry)));
            }
            menu.show(this, e.getScreenX(), e.getScreenY());
            e.consume();
        });
        update(run);
    }

    static MenuItem item(String key, Runnable action) {
        MenuItem item = new MenuItem(I18n.t(key));
        item.setOnAction(e -> action.run());
        return item;
    }

    public ScriptEntry getEntry() {
        return entry;
    }

    private boolean isActive() {
        return run != null && run.isActive();
    }

    public void setSelected(boolean selected) {
        pseudoClassStateChanged(SELECTED, selected);
        sheet.setVisible(selected);
        setViewOrder(selected ? 1 : 0); // under its neighbors: the shoulders reach into them
    }

    /** While it is being carried to another place in the list. */
    public void setDragged(boolean dragged) {
        pseudoClassStateChanged(DRAGGED, dragged);
    }

    public void update(ScriptRun run) {
        this.run = run;
        RunState state = run == null ? RunState.IDLE : run.getState();
        mark.setState(state);
        boolean failed = state == RunState.FAILED;
        boolean active = state.isActive();
        pseudoClassStateChanged(FAILED, failed);
        pseudoClassStateChanged(ACTIVE, active);

        ScriptRun.Step current = run == null ? null : run.currentStep();
        if (failed) {
            second.setText(RunText.failure(run));
        } else if (state == RunState.WAITING) {
            second.setText(I18n.t("run.waitingShort"));
        } else if (current != null) {
            second.setText(current.getCommand());
        } else {
            second.setText(String.join("; ", entry.getCommands()));
        }

        toggle.setGraphic(active ? Icons.STOP.create() : Icons.PLAY.create());
        toggle.getTooltip().setText(I18n.t(active ? "script.stop" : "script.run"));
        toggle.setAccessibleText(toggle.getTooltip().getText());
        toggle.setDisable(state == RunState.STOPPING);
        tick();
    }

    public void tick() {
        time.setText(run != null && run.getState() == RunState.RUNNING ? RunText.duration(run.elapsedMillis()) : "");
    }

    @Override
    protected void layoutChildren() {
        super.layoutChildren();
        double w = getWidth();
        double h = getHeight();
        double r = CORNER;
        // Rounded on the left, flared on the right: -r..h+r is taller than the row itself.
        sheet.setContent(String.format(Locale.ROOT,
                "M%1$.1f %2$.1f Q%1$.1f 0 %3$.1f 0 H%4$.1f Q0 0 0 %5$.1f V%6$.1f Q0 %7$.1f %4$.1f %7$.1f H%3$.1f "
                        + "Q%1$.1f %7$.1f %1$.1f %8$.1f Z",
                w, -r, w - r, r, r, h - r, h, h + r));
    }
}
