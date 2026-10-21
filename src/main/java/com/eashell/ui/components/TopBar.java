package com.eashell.ui.components;

import com.eashell.util.Constants;
import com.eashell.util.I18n;
import com.eashell.util.StyleManager;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

import java.util.Timer;
import java.util.TimerTask;
import java.util.function.Supplier;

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

    // Function that returns number of running processes
    private final Supplier<Integer> runningCountSupplier;

    public TopBar(Runnable onAddScript, Runnable onStopAll, Runnable onSettings, Runnable onHelp,
                  Supplier<Integer> runningCountSupplier) {
        this.onAddScript = onAddScript;
        this.onStopAll = onStopAll;
        this.onSettings = onSettings;
        this.onHelp = onHelp;
        this.runningCountSupplier = runningCountSupplier;
        this.statusLabel = new Label(I18n.t("topbar.running", 0));

        initialize();
        startStatusUpdater(); // Start timer for counter updates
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
        // Text updates automatically every second via startStatusUpdater()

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

    /**
     * AUTOMATIC COUNTER UPDATE
     *
     * Creates a background timer that checks every second
     * the number of running processes and updates the "Running: X" text.
     *
     * This is needed because scripts can finish on their own (without clicking STOP),
     * and then the counter will automatically decrease.
     */
    private void startStatusUpdater() {
        Timer timer = new Timer(true); // true = daemon thread (terminates with application)

        timer.scheduleAtFixedRate(new TimerTask() {
            @Override
            public void run() {
                // Get current number of running processes
                int running = runningCountSupplier.get();

                // Update UI in JavaFX main thread
                Platform.runLater(() -> statusLabel.setText(I18n.t("topbar.running", running)));
            }
        }, 0, 1000); // Start immediately, repeat every 1000ms (1 second)
    }
}