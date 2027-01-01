package com.eashell.ui.dialogs;

import com.eashell.util.I18n;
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
        return action(I18n.t("button.ok"));
    }

    /** The dialog's main button, named after what it does: "Save", "Delete". */
    public static ButtonType action(String text) {
        return new ButtonType(text, ButtonData.OK_DONE);
    }

    public static ButtonType cancel() {
        return new ButtonType(I18n.t("button.cancel"), ButtonData.CANCEL_CLOSE);
    }

    public static ButtonType close() {
        return new ButtonType(I18n.t("button.close"), ButtonData.CANCEL_CLOSE);
    }

    private DialogButtons() {}
}
