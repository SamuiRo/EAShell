package com.eashell.ui.dialogs;

import com.eashell.util.Constants;
import com.eashell.util.I18n;
import com.eashell.util.StyleManager;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.control.TextArea;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.util.Optional;

/**
 * NOTE DIALOG - edit the note behind a (?) badge, for a script or a whole group
 *
 * ┌─ Note ─────────────────────────────────────┐
 * │ Note for group: Web                        │
 * ├────────────────────────────────────────────┤
 * │ ┌────────────────────────────────────────┐ │
 * │ │ What it does, when to run it, in which │ │
 * │ │ order...                               │ │
 * │ └────────────────────────────────────────┘ │
 * │                            [ OK ] [Cancel] │
 * └────────────────────────────────────────────┘
 *
 * Clearing the text and pressing OK removes the note. Knows nothing about where the note is
 * stored - MainWindow does that.
 */
public class NoteDialog {

    /** @return the new note ("" = remove it), or empty if cancelled */
    public static Optional<String> show(Window owner, String header, String currentNote) {
        Dialog<String> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle(I18n.t("note.title"));
        dialog.setHeaderText(header);

        DialogPane dialogPane = dialog.getDialogPane();
        StyleManager.attachStylesheets(dialogPane); // dialogs don't inherit the main scene's sheets
        dialogPane.getStyleClass().add("app-dialog");
        dialogPane.setPrefWidth(Constants.NOTE_DIALOG_WIDTH);
        ButtonType okType = DialogButtons.ok(); // translated - see DialogButtons
        ButtonType cancelType = DialogButtons.cancel();
        dialogPane.getButtonTypes().addAll(okType, cancelType);
        dialogPane.lookupButton(okType).getStyleClass().addAll("btn-large", StyleManager.BTN_ACCENT);
        dialogPane.lookupButton(cancelType).getStyleClass().addAll("btn-large", StyleManager.BTN_NEUTRAL);

        TextArea noteArea = new TextArea(currentNote == null ? "" : currentNote);
        noteArea.setPromptText(I18n.t("note.prompt"));
        noteArea.setWrapText(true);
        noteArea.setPrefRowCount(5);

        VBox content = new VBox(noteArea);
        content.setPadding(new Insets(16));
        dialogPane.setContent(content);
        Platform.runLater(noteArea::requestFocus);

        dialog.setResultConverter(btn -> btn == okType ? noteArea.getText().strip() : null);
        return dialog.showAndWait();
    }
}
