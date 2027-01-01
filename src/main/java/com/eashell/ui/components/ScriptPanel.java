package com.eashell.ui.components;

import com.eashell.model.ScriptEntry;
import com.eashell.service.ConsoleLine;
import com.eashell.service.RunState;
import com.eashell.service.ScriptRun;
import com.eashell.util.I18n;
import com.eashell.util.RunText;
import javafx.collections.ListChangeListener;
import javafx.css.PseudoClass;
import javafx.geometry.Bounds;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.OverrunStyle;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.util.List;

/**
 * THE SELECTED SCRIPT (RIGHT SIDE OF THE WINDOW)
 *
 * ┌───────────────────────────────────────────────────────┐
 * │ Web                             [restart] [■ Stop] [⋯]│
 * │ Running, 4:05    P:\shop-app\web                      │
 * │ The note, if there is one                             │
 * │ ( ✓ npm install  )( npm run dev             4:02 )    │ <- CommandSteps
 * ├───────────────────────────────────────────────────────┤
 * │ Output                                          [clr] │ <- ConsoleView, or an imprint
 * │ ...                                   [To the end ↓]  │    of a shell while it is empty
 * │ [ Answer the program...                          ⏎ ]  │ <- only while it runs
 * └───────────────────────────────────────────────────────┘
 *
 * With no scripts at all the whole panel is a welcome: what this is and how to begin.
 */
public class ScriptPanel extends StackPane {
    private static final PseudoClass FAILED = PseudoClass.getPseudoClass("failed");
    private static final PseudoClass RUNNING = PseudoClass.getPseudoClass("running");

    /** What the panel can ask for, besides what a row can. */
    public interface Actions extends ScriptRow.Actions {
        void restart(ScriptEntry entry);

        void openLink(String url);

        void newScript();

        void linkProject();
    }

    private final Actions actions;
    private final VBox scriptView;
    private final Node welcome;

    private final Label name = new Label();
    private final Label status = new Label();
    private final Hyperlink folder = new Hyperlink();
    private final Label note = new Label();
    private final Button restart;
    private final Button toggle = new Button();
    private final ContextMenu moreMenu = new ContextMenu();
    private final CommandSteps steps = new CommandSteps();
    private final ConsoleView console;
    private final VBox idle;
    private final Label idleTitle = new Label();
    private final Label idleText = new Label();
    private final Node shell;
    private final Button toEnd;
    private final Button clear;
    private final HBox inputBar;
    private final TextField input = new TextField();

    private final ListChangeListener<ConsoleLine> outputListener = change -> updateOutput();

    private ScriptEntry entry;
    private ScriptRun run;

    public ScriptPanel(Actions actions) {
        this.actions = actions;
        getStyleClass().add("script-panel");

        // === NAME AND ACTIONS ===
        name.getStyleClass().add("script-name");
        name.setMinWidth(0);
        name.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(name, Priority.ALWAYS);
        restart = Icons.RESTART.button(I18n.t("script.restart"), () -> actions.restart(entry));
        toggle.getStyleClass().add("main-button");
        toggle.setMinWidth(USE_PREF_SIZE);
        toggle.setOnAction(e -> actions.toggle(entry));
        Button more = Icons.MORE.button(I18n.t("list.more"), () -> { });
        more.setOnAction(e -> {
            Bounds b = more.localToScreen(more.getBoundsInLocal());
            moreMenu.show(more, b.getMinX() - 120, b.getMaxY() + 4);
        });
        HBox titleRow = new HBox(6, name, restart, toggle, more);
        titleRow.setAlignment(Pos.CENTER_LEFT);

        // === STATE AND FOLDER ===
        status.getStyleClass().add("script-status");
        status.setMinWidth(USE_PREF_SIZE);
        folder.getStyleClass().add("script-folder");
        folder.setTextOverrun(OverrunStyle.CENTER_ELLIPSIS);
        folder.setMinWidth(0);
        folder.setTooltip(new Tooltip());
        folder.setOnAction(e -> {
            folder.setVisited(false);
            actions.openFolder(entry);
        });
        HBox factRow = new HBox(14, status, folder);
        factRow.setAlignment(Pos.CENTER_LEFT);
        note.getStyleClass().add("script-note");
        note.setWrapText(true);
        note.setMinHeight(USE_PREF_SIZE);

        VBox header = new VBox(titleRow, factRow, note, steps);
        header.getStyleClass().add("script-header");

        // === CONSOLE ===
        console = new ConsoleView(actions::openLink);
        idleTitle.getStyleClass().add("idle-title");
        idleText.getStyleClass().add("idle-text");
        idleText.setWrapText(true);
        idle = new VBox(6, idleTitle, idleText);
        idle.getStyleClass().add("idle");
        idle.setMouseTransparent(true);
        idle.setMaxSize(USE_PREF_SIZE, USE_PREF_SIZE);
        StackPane.setAlignment(idle, Pos.TOP_LEFT);
        shell = new ShellImprint();

        clear = Icons.CLEAR.button(I18n.t("console.clear"), () -> run.getConsole().clear());
        clear.getStyleClass().add("console-button");
        StackPane.setAlignment(clear, Pos.TOP_RIGHT);
        toEnd = new Button(I18n.t("console.toEnd"), Icons.DOWN.create());
        toEnd.getStyleClass().add("to-end");
        toEnd.setOnAction(e -> console.jumpToEnd());
        toEnd.visibleProperty().bind(console.followingProperty().not());
        StackPane.setAlignment(toEnd, Pos.BOTTOM_CENTER);
        StackPane output = new StackPane(shell, console, idle, clear, toEnd);
        output.getStyleClass().add("output");
        output.setMinHeight(0);
        VBox.setVgrow(output, Priority.ALWAYS);

        // === ANSWER ===
        input.setPromptText(I18n.t("console.stdinPrompt"));
        input.getStyleClass().add("answer-field");
        input.setOnAction(e -> send());
        HBox.setHgrow(input, Priority.ALWAYS);
        Button send = new Button(I18n.t("console.send"));
        send.getStyleClass().add("text-button");
        send.setMinWidth(USE_PREF_SIZE);
        send.disableProperty().bind(input.textProperty().isEmpty());
        send.setOnAction(e -> send());
        inputBar = new HBox(8, input, send);
        inputBar.getStyleClass().add("answer-bar");
        inputBar.setAlignment(Pos.CENTER_LEFT);

        scriptView = new VBox(header, output, inputBar);
        welcome = createWelcome();
        getChildren().addAll(welcome, scriptView);
        show(null, null);
    }

    private void send() {
        if (!input.getText().isEmpty() && run != null && run.sendInput(input.getText())) {
            input.clear();
            console.jumpToEnd();
        }
    }

    private Node createWelcome() {
        Label title = new Label(I18n.t("welcome.title"));
        title.getStyleClass().add("welcome-title");
        title.setWrapText(true);
        Label text = new Label(I18n.t("welcome.text"));
        text.getStyleClass().add("welcome-text");
        text.setWrapText(true);
        Button create = new Button(I18n.t("list.newScript"), Icons.PLUS.create());
        create.getStyleClass().addAll("main-button", "pearl");
        create.setOnAction(e -> actions.newScript());
        Button link = new Button(I18n.t("list.linkProject"), Icons.LINK.create());
        link.getStyleClass().add("second-button");
        link.setOnAction(e -> actions.linkProject());
        HBox buttons = new HBox(10, create, link);
        buttons.getStyleClass().add("welcome-buttons");
        VBox texts = new VBox(title, text, buttons);
        texts.getStyleClass().add("welcome");
        texts.setMaxSize(USE_PREF_SIZE, USE_PREF_SIZE);
        StackPane.setAlignment(texts, Pos.TOP_LEFT);
        StackPane box = new StackPane(new ShellImprint(), texts);
        box.getStyleClass().add("output");
        return box;
    }

    // =========================================================================
    // STATE
    // =========================================================================

    /** Shows a script and its latest run (null = not run yet); entry null = there are no scripts. */
    public void show(ScriptEntry entry, ScriptRun run) {
        boolean sameScript = this.entry != null && entry != null && this.entry.getId().equals(entry.getId());
        this.entry = entry;
        welcome.setVisible(entry == null);
        scriptView.setVisible(entry != null);
        if (entry == null) {
            return;
        }
        name.setText(entry.getName());
        name.setTooltip(new Tooltip(entry.getName()));
        folder.setText(entry.getWorkingDir());
        folder.getTooltip().setText(I18n.t("script.openFolder") + "\n" + entry.getWorkingDir());
        show(note, entry.getNote() != null);
        note.setText(entry.getNote() == null ? "" : entry.getNote());

        moreMenu.getItems().setAll(ScriptRow.item("script.openFolder", () -> actions.openFolder(entry)));
        if (!entry.isLinked()) {
            moreMenu.getItems().addAll(0, List.of(
                    ScriptRow.item("script.edit", () -> actions.edit(entry)),
                    ScriptRow.item("script.editNote", () -> actions.editNote(entry))));
            moreMenu.getItems().add(ScriptRow.item("script.delete", () -> actions.delete(entry)));
        }
        if (!sameScript) {
            input.clear();
        }
        update(run);
    }

    /** The run changed: started, moved on to the next command, finished. */
    public void update(ScriptRun run) {
        if (this.run != run) {
            if (this.run != null) {
                this.run.getConsole().getLines().removeListener(outputListener);
            }
            this.run = run;
            console.show(run == null ? null : run.getConsole());
            if (run != null) {
                run.getConsole().getLines().addListener(outputListener);
            }
        }
        RunState state = run == null ? RunState.IDLE : run.getState();
        boolean active = state.isActive();
        pseudoClassStateChanged(FAILED, state == RunState.FAILED);
        pseudoClassStateChanged(RUNNING, active);

        steps.show(entry.getCommands(), run);
        toggle.setText(I18n.t(active ? "script.stop" : "script.run"));
        toggle.setGraphic(active ? Icons.STOP.create() : Icons.PLAY.create());
        toggle.setTooltip(new Tooltip(I18n.t(active ? "script.stop.tooltip" : "script.run.tooltip")));
        toggle.getStyleClass().remove("pearl");
        if (!active) {
            toggle.getStyleClass().add("pearl");
        }
        toggle.setDisable(state == RunState.STOPPING);
        show(restart, state == RunState.RUNNING);
        show(inputBar, state == RunState.RUNNING);
        tick();
        updateOutput();
    }

    /** Once a second while something runs. */
    public void tick() {
        if (entry != null) {
            status.setText(RunText.describe(run));
            steps.tick();
        }
    }

    private void updateOutput() {
        boolean empty = run == null || run.getConsole().getLines().isEmpty();
        RunState state = run == null ? RunState.IDLE : run.getState();
        console.setVisible(!empty);
        clear.setVisible(!empty);
        idle.setVisible(empty);
        shell.setVisible(empty);
        if (!empty) {
            return;
        }
        if (run != null && run.getProblem() != null) {
            idleTitle.setText(I18n.t("run.notStarted"));
            idleText.setText(run.getProblem());
        } else if (state.isActive()) {
            idleTitle.setText(I18n.t("idle.noOutputYet"));
            idleText.setText("");
        } else if (state == RunState.IDLE) {
            idleTitle.setText(I18n.t("idle.title"));
            idleText.setText(I18n.t("idle.text"));
        } else {
            idleTitle.setText(I18n.t("idle.noOutput"));
            idleText.setText("");
        }
    }

    public void setWrapText(boolean wrapText) {
        console.setWrapText(wrapText);
    }

    public void setAnimated(boolean animated) {
        steps.setAnimated(animated);
    }

    private static void show(Node node, boolean shown) {
        node.setVisible(shown);
        node.setManaged(shown);
    }
}
