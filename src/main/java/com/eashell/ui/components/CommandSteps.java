package com.eashell.ui.components;

import com.eashell.service.RunState;
import com.eashell.service.ScriptRun;
import com.eashell.util.Constants;
import com.eashell.util.I18n;
import com.eashell.util.RunText;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.OverrunStyle;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.SVGPath;
import javafx.util.Duration;

import java.util.List;
import java.util.Locale;

/**
 * THE SCRIPT'S COMMANDS AS CHAMBERS OF A SHELL
 *
 * A nautilus grows by adding one chamber after another and lives in the newest one. A script
 * runs the same way: each command is a chamber, and the one being executed is lit.
 *
 *   ╭───────────────╮────────────────╮──────────╮
 *   │ ✓ npm install  )  npm run build )  deploy  )
 *   ╰───────────────╯────────────────╯──────────╯
 *      done, 3s         running          next
 *
 * The chambers share the width; the running one gets more of it.
 */
public class CommandSteps extends HBox {
    private static final double BULGE = 11;  // how far the curved wall reaches into the next chamber
    private static final double SEAM = 2;
    private static final double ROUNDING = 5;

    private boolean animated = true;

    public CommandSteps() {
        super(-BULGE + SEAM);
        getStyleClass().add("command-steps");
        setFillHeight(true);
    }

    public void setAnimated(boolean animated) {
        this.animated = animated;
        getChildren().forEach(node -> ((Chamber) node).setAnimated(animated));
    }

    /**
     * @param commands the script as it is now
     * @param run      null if the script hasn't been run yet - then the commands are just listed.
     *                 So they are if the script was edited since it ran: the results belong to
     *                 commands it no longer has. A run still going shows what it is really doing.
     */
    public void show(List<String> commands, ScriptRun run) {
        getChildren().forEach(node -> ((Chamber) node).setAnimated(false));
        getChildren().clear();
        boolean fromRun = run != null && (run.isActive()
                || run.getSteps().stream().map(ScriptRun.Step::getCommand).toList().equals(commands));
        int count = fromRun ? run.getSteps().size() : commands.size();
        for (int i = 0; i < count; i++) {
            ScriptRun.Step step = fromRun ? run.getSteps().get(i) : null;
            Chamber chamber = new Chamber(step == null ? commands.get(i) : step.getCommand(), step, i == 0,
                    animated);
            HBox.setHgrow(chamber, Priority.ALWAYS);
            getChildren().add(chamber);
        }
    }

    /** Refreshes the running chamber's time without rebuilding anything. */
    public void tick() {
        getChildren().forEach(node -> ((Chamber) node).updateTime());
    }

    private static class Chamber extends StackPane {
        private final boolean first;
        private final ScriptRun.Step step;
        private final Label time = new Label();
        private final SVGPath clip = new SVGPath();
        private final Region fill = new Region();
        private final Region sheen = new Region();
        private Timeline shimmer;

        Chamber(String command, ScriptRun.Step step, boolean first, boolean animated) {
            this.first = first;
            this.step = step;
            RunState state = step == null ? RunState.IDLE : step.getState();
            getStyleClass().addAll("chamber", "chamber-" + state.name().toLowerCase());

            fill.getStyleClass().add("chamber-fill");
            StackPane surface = new StackPane(fill);
            surface.setManaged(false);
            surface.setClip(clip);
            if (state == RunState.RUNNING) {
                sheen.getStyleClass().add("chamber-sheen");
                sheen.setManaged(false);
                surface.getChildren().add(sheen);
                setAnimated(animated);
            }

            Label text = new Label(command);
            text.getStyleClass().add("chamber-command");
            text.setTextOverrun(OverrunStyle.ELLIPSIS);
            text.setMinWidth(0);
            text.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(text, Priority.ALWAYS);
            HBox content = new HBox(8);
            content.setAlignment(Pos.CENTER_LEFT);
            content.setPadding(new Insets(0, BULGE + 6, 0, first ? 14 : BULGE + 11));
            if (state == RunState.SUCCEEDED) {
                content.getChildren().add(Icons.CHECK.create());
            } else if (state == RunState.FAILED) {
                content.getChildren().add(Icons.CROSS.create());
            }
            time.getStyleClass().add("chamber-time");
            time.setMinWidth(USE_PREF_SIZE);
            content.getChildren().addAll(text, time);
            content.setMinWidth(0);
            getChildren().addAll(surface, content);

            setMinWidth(Constants.STEP_MIN_WIDTH);
            setPrefWidth(state == RunState.RUNNING ? Constants.STEP_RUNNING_WIDTH : Constants.STEP_WIDTH);
            setMaxWidth(state == RunState.RUNNING ? Constants.STEP_RUNNING_MAX_WIDTH : Constants.STEP_MAX_WIDTH);
            setMinHeight(Constants.STEP_HEIGHT);
            setPrefHeight(Constants.STEP_HEIGHT);
            setMaxHeight(Constants.STEP_HEIGHT);
            Tooltip tooltip = new Tooltip(command + (state == RunState.FAILED && step.getExitCode() != null
                    ? "\n" + I18n.t("run.failed", step.getExitCode().toString()) : ""));
            tooltip.setWrapText(true);
            tooltip.setMaxWidth(Constants.NOTE_TOOLTIP_MAX_WIDTH);
            Tooltip.install(this, tooltip);
            updateTime();
        }

        void setAnimated(boolean animated) {
            if (shimmer != null) {
                shimmer.stop();
                shimmer = null;
            }
            if (!animated || step == null || step.getState() != RunState.RUNNING) {
                return;
            }
            shimmer = new Timeline(Constants.SHIMMER_FPS,
                    new KeyFrame(Duration.ZERO, new KeyValue(sheen.translateXProperty(), 0)),
                    new KeyFrame(Duration.seconds(Constants.SHIMMER_SECONDS),
                            new KeyValue(sheen.translateXProperty(), -Constants.SHIMMER_PERIOD)));
            shimmer.setCycleCount(Animation.INDEFINITE);
            shimmer.play();
        }

        void updateTime() {
            boolean show = step != null && step.getState() != RunState.IDLE;
            time.setText(show ? RunText.duration(step.elapsedMillis()) : "");
        }

        @Override
        protected void layoutChildren() {
            super.layoutChildren();
            double w = getWidth();
            double h = getHeight();
            getChildren().get(0).resizeRelocate(0, 0, w, h);
            fill.resizeRelocate(0, 0, w, h);
            sheen.resizeRelocate(0, 0, w + Constants.SHIMMER_PERIOD, h);
            clip.setContent(outline(w, h));
        }

        private String outline(double w, double h) {
            double wall = w - BULGE;
            double reach = BULGE * 4 / 3; // a Bezier curve gets 3/4 of the way to its control points
            String left = first
                    ? String.format(Locale.ROOT, "M%1$.1f 0 ", ROUNDING)
                    : "M0 0 ";
            String right = String.format(Locale.ROOT,
                    "H%1$.1f C%2$.1f 0 %2$.1f %3$.1f %1$.1f %3$.1f ", wall, wall + reach, h);
            String close = first
                    ? String.format(Locale.ROOT, "H%1$.1f Q0 %2$.1f 0 %3$.1f V%1$.1f Q0 0 %1$.1f 0 Z",
                            ROUNDING, h, h - ROUNDING)
                    : String.format(Locale.ROOT, "H0 C%1$.1f %2$.1f %1$.1f 0 0 0 Z", reach, h);
            return left + right + close;
        }
    }
}
