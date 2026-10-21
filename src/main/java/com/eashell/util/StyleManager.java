package com.eashell.util;

import javafx.beans.binding.Bindings;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;

/**
 * Style-class-name constants and factory helpers for the app's look.
 *
 * All actual colors and CSS rules live in {@code /styles/app.css} (plus the active theme's
 * palette from {@code /styles/themes/}, see {@link Theme}), not here - this class only picks
 * WHICH style class(es) a node gets, and owns the one stylesheet list every scene and dialog
 * binds to ({@link #attachStylesheets}). Palette
 * colors are custom properties on {@code .root} in that file, referenced by every rule that
 * needs them, so a color exists in exactly one place.
 */
public class StyleManager {
    private static final String APP_STYLESHEET =
            StyleManager.class.getResource("/styles/app.css").toExternalForm();

    // The app's active stylesheet list: app.css, then the current theme's palette (if any).
    // Every scene root / dialog pane binds its own getStylesheets() to this one list via
    // attachStylesheets(), so switching theme restyles everything at once - including a
    // dialog that is open at that moment (the Settings dialog's live preview relies on it).
    private static final ObservableList<String> STYLESHEETS =
            FXCollections.observableArrayList(APP_STYLESHEET);

    /** Binds a parent's stylesheets to the active app + theme list. */
    public static void attachStylesheets(Parent parent) {
        Bindings.bindContent(parent.getStylesheets(), STYLESHEETS);
    }

    /** Same, for a whole scene (the main window) - popups owned by it follow the scene's sheets. */
    public static void attachStylesheets(Scene scene) {
        Bindings.bindContent(scene.getStylesheets(), STYLESHEETS);
    }

    /** Switches the active theme. Must be called on the FX thread. */
    public static void setTheme(Theme theme) {
        String themeSheet = theme.getStylesheet();
        if (themeSheet == null) {
            STYLESHEETS.setAll(APP_STYLESHEET);
        } else {
            STYLESHEETS.setAll(APP_STYLESHEET,
                    StyleManager.class.getResource(themeSheet).toExternalForm());
        }
    }

    // Button roles, named by what they mean rather than what hue they happen to be today.
    public static final String BTN_PRIMARY = "btn-primary"; // gradient - the one prominent action (+ NEW SCRIPT)
    public static final String BTN_ACCENT = "btn-accent";   // RUN / RUN GROUP
    public static final String BTN_NEUTRAL = "btn-neutral"; // EDIT / Browse / CLEAR
    public static final String BTN_DANGER = "btn-danger";   // DELETE / STOP / STOP ALL
    public static final String BTN_ICON = "btn-icon";       // compact padding: ⚙ / ? in the top bar

    public static Button createStyledButton(String text, String roleStyleClass) {
        Button btn = new Button(text);
        btn.getStyleClass().addAll("btn-large", roleStyleClass);
        return btn;
    }

    public static Button createSmallButton(String text, String roleStyleClass) {
        Button btn = new Button(text);
        btn.getStyleClass().addAll("btn-small", roleStyleClass);
        return btn;
    }

    public static Label createLabel(String text) {
        Label lbl = new Label(text);
        lbl.getStyleClass().add("form-label");
        return lbl;
    }

    // Status indicators (⚫/🟡/🟢)
    private static final String STATUS_RUNNING_CLASS = "status-running";
    private static final String STATUS_QUEUED_CLASS = "status-queued";
    private static final String STATUS_STOPPED_CLASS = "status-stopped";

    public static void setRunningStatus(Label label) {
        label.setText(Constants.STATUS_RUNNING);
        label.getStyleClass().removeAll(STATUS_RUNNING_CLASS, STATUS_QUEUED_CLASS, STATUS_STOPPED_CLASS);
        label.getStyleClass().add(STATUS_RUNNING_CLASS);
    }

    public static void setQueuedStatus(Label label) {
        label.setText(Constants.STATUS_QUEUED);
        label.getStyleClass().removeAll(STATUS_RUNNING_CLASS, STATUS_QUEUED_CLASS, STATUS_STOPPED_CLASS);
        label.getStyleClass().add(STATUS_QUEUED_CLASS);
    }

    public static void setStoppedStatus(Label label) {
        label.setText(Constants.STATUS_STOPPED);
        label.getStyleClass().removeAll(STATUS_RUNNING_CLASS, STATUS_QUEUED_CLASS, STATUS_STOPPED_CLASS);
        label.getStyleClass().add(STATUS_STOPPED_CLASS);
    }

    private StyleManager() {} // Prevent instantiation
}
