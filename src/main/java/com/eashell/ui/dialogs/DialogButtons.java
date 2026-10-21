package com.eashell.ui.dialogs;

import com.eashell.util.Constants;
import com.eashell.util.I18n;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar.ButtonData;
import javafx.scene.control.ButtonType;

/**
 * Translated replacements for ButtonType.OK / CANCEL / CLOSE.
 *
 * The built-in ButtonTypes take their text from JavaFX's own resource bundles, which follow
 * the JVM locale and have no Ukrainian translation - so they'd stay English in a Ukrainian
 * UI. These carry the same ButtonData (which decides placement and Enter/Esc behavior) with
 * text from our bundles.
 *
 * Each call returns a new instance: compare a dialog's result against the instance that
 * dialog was built with, never against ButtonType.OK.
 */
public final class DialogButtons {

    public static ButtonType ok() {
        return new ButtonType(I18n.t("button.ok"), ButtonData.OK_DONE);
    }

    public static ButtonType cancel() {
        return new ButtonType(I18n.t("button.cancel"), ButtonData.CANCEL_CLOSE);
    }

    public static ButtonType close() {
        return new ButtonType(I18n.t("button.close"), ButtonData.CANCEL_CLOSE);
    }

    /**
     * A one-button message box with nothing left untranslated: Alert's default title and
     * header ("Warning", "Information") also come from JavaFX's own bundle, so they are
     * replaced by the app name and no header.
     */
    public static Alert messageBox(Alert.AlertType type, String text) {
        Alert alert = new Alert(type, text, ok());
        alert.setTitle(Constants.APP_TITLE);
        alert.setHeaderText(null);
        return alert;
    }

    private DialogButtons() {}
}
