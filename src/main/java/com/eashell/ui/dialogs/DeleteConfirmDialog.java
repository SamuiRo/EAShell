package com.eashell.ui.dialogs;

import com.eashell.model.ScriptEntry;
import com.eashell.util.I18n;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;

import java.util.Optional;

public class DeleteConfirmDialog {

    public static boolean confirm(ScriptEntry entry) {
        ButtonType ok = DialogButtons.ok();
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, "", ok, DialogButtons.cancel());
        alert.setTitle(I18n.t("delete.title"));
        alert.setHeaderText(I18n.t("delete.header", entry.getName()));
        alert.setContentText(I18n.t("delete.content"));

        Optional<ButtonType> result = alert.showAndWait();
        return result.isPresent() && result.get() == ok;
    }

    public static void showAlreadyRunning() {
        Alert alert = new Alert(Alert.AlertType.WARNING, "", DialogButtons.ok());
        alert.setTitle(I18n.t("running.title"));
        alert.setHeaderText(I18n.t("running.header"));
        alert.setContentText(I18n.t("running.content"));
        alert.showAndWait();
    }
}