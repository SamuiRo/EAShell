package com.eashell.ui.dialogs;

import com.eashell.util.Constants;
import com.eashell.util.I18n;
import javafx.application.Platform;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.TextArea;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.util.Optional;

/**
 * NOTE DIALOG - edit the note of a script or a whole group
 *
 * ┌─ Note ─────────────────────────────────────┐
 * │ Note for group: Web                        │
 * │ ┌────────────────────────────────────────┐ │
 * │ │ What it does, when to run it, in which │ │
 * │ │ order...                               │ │
 * │ └────────────────────────────────────────┘ │
 * │                          [ Save ] [Cancel] │
 * └────────────────────────────────────────────┘
 *
 * Clearing the text and saving removes the note. Knows nothing about where the note is
 * stored - MainWindow does that.
 */
public class NoteDialog {

    /** @return the new note ("" = remove it), or empty if cancelled */
    public static Optional<String> show(Window owner, String header, String currentNote) {
        Dialog<String> dialog = new Dialog<>();
        ButtonType save = DialogButtons.action(I18n.t("button.save"));
        Dialogs.setUp(dialog, owner, I18n.t("note.title"), save, DialogButtons.cancel());

        TextArea noteArea = new TextArea(currentNote == null ? "" : currentNote);
        noteArea.setPromptText(I18n.t("note.prompt"));
        noteArea.setWrapText(true);
        noteArea.setPrefRowCount(6);

        VBox content = new VBox(14, Dialogs.heading(header), noteArea);
        content.getStyleClass().add("dialog-text");
        content.setPrefWidth(Constants.NOTE_DIALOG_WIDTH);
        dialog.getDialogPane().setContent(content);
        Platform.runLater(noteArea::requestFocus);

        dialog.setResultConverter(btn -> btn == save ? noteArea.getText().strip() : null);
        return dialog.showAndWait();
    }
}
