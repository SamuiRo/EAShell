package com.eashell.util;

import javafx.beans.binding.Bindings;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.scene.Parent;
import javafx.scene.Scene;

/**
 * Owns the one stylesheet list every scene and dialog binds to ({@link #attachStylesheets}).
 *
 * All colors and rules live in {@code /styles/app.css}, plus the active theme's palette from
 * {@code /styles/themes/} (see {@link Theme}). Components only name style classes; palette
 * colors are custom properties on {@code .root}, so a color exists in exactly one place per
 * theme.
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

    private StyleManager() {} // Prevent instantiation
}
