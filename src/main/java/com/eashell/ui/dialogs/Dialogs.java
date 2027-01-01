package com.eashell.ui.dialogs;

import com.eashell.util.Constants;
import com.eashell.util.StyleManager;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar.ButtonData;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.util.Objects;

/**
 * What every dialog shares: the app's look, and the two plain ones - a message and a question.
 *
 * Alert isn't used: its white header with a stock icon can't be made to belong to the app, and
 * its default texts aren't translated.
 */
public final class Dialogs {

    /** Gives a dialog the app's styles and its buttons. Call before adding content. */
    public static void setUp(Dialog<?> dialog, Window owner, String title, ButtonType... buttons) {
        if (owner != null) {
            dialog.initOwner(owner); // also places it over the window and lends it the icon
        }
        dialog.setTitle(title);
        DialogPane pane = dialog.getDialogPane();
        StyleManager.attachStylesheets(pane); // dialogs don't inherit the main scene's sheets
        pane.getStyleClass().add("app-dialog");
        pane.getButtonTypes().addAll(buttons);
        for (ButtonType type : buttons) {
            pane.lookupButton(type).getStyleClass().addAll(type.getButtonData() == ButtonData.OK_DONE
                    ? new String[]{"main-button", "pearl"} : new String[]{"second-button"});
        }
        if (owner == null) {
            dialog.setOnShowing(e -> ((Stage) pane.getScene().getWindow()).getIcons().add(
                    new Image(Objects.requireNonNull(Dialogs.class.getResourceAsStream("/app.png")))));
        }
    }

    public static void message(Window owner, String heading, String text) {
        Dialog<ButtonType> dialog = new Dialog<>();
        setUp(dialog, owner, Constants.APP_TITLE, DialogButtons.ok());
        dialog.getDialogPane().setContent(text(heading, text));
        dialog.showAndWait();
    }

    /**
     * @param action what the confirming button says - the thing it does, not "OK"
     * @param danger the action destroys something; the other button is then the default one
     */
    public static boolean confirm(Window owner, String heading, String text, String action, boolean danger) {
        Dialog<ButtonType> dialog = new Dialog<>();
        ButtonType yes = DialogButtons.action(action);
        ButtonType no = DialogButtons.cancel();
        setUp(dialog, owner, Constants.APP_TITLE, yes, no);
        if (danger) {
            Node button = dialog.getDialogPane().lookupButton(yes);
            button.getStyleClass().remove("pearl");
            button.getStyleClass().add("danger");
            Button keep = (Button) dialog.getDialogPane().lookupButton(no);
            ((Button) button).setDefaultButton(false);
            keep.setDefaultButton(true);
            dialog.setOnShown(e -> keep.requestFocus());
        }
        dialog.getDialogPane().setContent(text(heading, text));
        return dialog.showAndWait().orElse(no) == yes;
    }

    private static VBox text(String heading, String text) {
        VBox box = new VBox(8, heading(heading), paragraph(text));
        box.getStyleClass().add("dialog-text");
        box.setPrefWidth(Constants.MESSAGE_DIALOG_WIDTH);
        return box;
    }

    static Label heading(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("dialog-heading");
        label.setWrapText(true);
        return label;
    }

    static Label paragraph(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("dialog-paragraph");
        label.setWrapText(true);
        return label;
    }

    /** A form field with its label above it, and optionally a hint below. */
    static VBox field(String label, Node field, String hint) {
        Label name = new Label(label);
        name.getStyleClass().add("form-label");
        name.setLabelFor(field);
        VBox box = new VBox(5, name, field);
        if (hint != null) {
            Label hintLabel = new Label(hint);
            hintLabel.getStyleClass().add("form-hint");
            hintLabel.setWrapText(true);
            box.getChildren().add(hintLabel);
        }
        return box;
    }

    private Dialogs() {}
}
