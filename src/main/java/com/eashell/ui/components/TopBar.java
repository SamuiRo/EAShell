package com.eashell.ui.components;

import com.eashell.util.Constants;
import com.eashell.util.I18n;
import com.eashell.util.StyleManager;
import javafx.beans.binding.Bindings;
import javafx.beans.value.ObservableIntegerValue;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

/**
 * TOP PANEL (HEADER)
 *
 * Displayed at the very top of the application window.
 * Contains application name, running script counter, and action buttons.
 *
 * Visual structure:
 * ┌───────────────────────────────────────────────────────────────────────────────┐
 * │ ⚡ Shell   Running: 2   [space]   [+ NEW SCRIPT] [⏹ STOP ALL]  [⚙ SETTINGS] [? HELP] │
 * └───────────────────────────────────────────────────────────────────────────────┘
 *   ^          ^             ^          ^              ^              ^            ^
 *   name       counter       spacer     add button     stop button    settings     help
 */
public class TopBar extends HBox {
    // Running script counter indicator ("Running: 0", "Running: 2", etc.)
    private final Label statusLabel;

    // Button callbacks
    private final Runnable onAddScript;  // Called when "+ NEW SCRIPT" is clicked
    private final Runnable onStopAll;    // Called when "⏹ STOP ALL" is clicked
    private final Runnable onSettings;   // Called when "⚙ SETTINGS" is clicked
    private final Runnable onHelp;       // Called when "? HELP" is clicked

    // Number of running (or queued) scripts, owned and updated by MainWindow on the FX thread
    private final ObservableIntegerValue runningCount;

    public TopBar(Runnable onAddScript, Runnable onStopAll, Runnable onSettings, Runnable onHelp,
                  ObservableIntegerValue runningCount) {
        this.onAddScript = onAddScript;
        this.onStopAll = onStopAll;
        this.onSettings = onSettings;
        this.onHelp = onHelp;
        this.runningCount = runningCount;
        this.statusLabel = new Label();

        initialize();
    }

    /**
     * INITIALIZE VISUAL ELEMENTS
     */
    private void initialize() {
        // Spacing between elements
        setSpacing(20);
        setPadding(new Insets(15, 20, 15, 20));
        setAlignment(Pos.CENTER_LEFT);

        // Dark gradient background with purple bottom border
        getStyleClass().add("top-bar");

        // === APPLICATION NAME "⚡ Shell" ===
        Label title = new Label(Constants.TITLE_LABEL); // "⚡ Shell"
        title.getStyleClass().add("app-title"); // Large text with gradient and glow

        // === RUNNING SCRIPT COUNTER ===
        statusLabel.setId("global-status");
        statusLabel.getStyleClass().add("status-label"); // Purple text
        // Bound, not polled: the text changes exactly when MainWindow changes the count -
        // a script finishing on its own included. (Replaced a 1 s Timer, IMPROVEMENTS item 19.)
        statusLabel.textProperty().bind(Bindings.createStringBinding(
                () -> I18n.t("topbar.running", runningCount.get()), runningCount));

        // === SPACER (EXPANDABLE SPACE) ===
        // Takes all available width, pushing buttons to the right
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        // === ADD NEW SCRIPT BUTTON ===
        Button addButton = StyleManager.createStyledButton(I18n.t("topbar.newScript"), StyleManager.BTN_PRIMARY);
        addButton.setOnAction(e -> onAddScript.run()); // Opens script creation dialog

        // === STOP ALL SCRIPTS BUTTON ===
        Button stopAllButton = StyleManager.createStyledButton(I18n.t("topbar.stopAll"), StyleManager.BTN_DANGER);
        stopAllButton.setOnAction(e -> onStopAll.run()); // Stops all active processes

        // === SETTINGS / HELP ===
        // Neutral (outlined) so they don't compete with the two action buttons.
        Button settingsButton = StyleManager.createStyledButton(I18n.t("topbar.settings"), StyleManager.BTN_NEUTRAL);
        settingsButton.getStyleClass().add(StyleManager.BTN_ICON);
        settingsButton.setTooltip(new Tooltip(I18n.t("topbar.settings.tooltip")));
        settingsButton.setOnAction(e -> onSettings.run());

        Button helpButton = StyleManager.createStyledButton(I18n.t("topbar.help"), StyleManager.BTN_NEUTRAL);
        helpButton.getStyleClass().add(StyleManager.BTN_ICON);
        helpButton.setTooltip(new Tooltip(I18n.t("topbar.help.tooltip")));
        helpButton.setOnAction(e -> onHelp.run());

        // Add all elements in horizontal order
        getChildren().addAll(title, statusLabel, spacer, addButton, stopAllButton, settingsButton, helpButton);
    }
}
