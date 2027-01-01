package com.eashell.ui.dialogs;

import com.eashell.model.ScriptEntry;
import com.eashell.util.Constants;
import com.eashell.util.I18n;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.Window;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * ADD / EDIT SCRIPT
 *
 * ┌─ New script ──────────────────────────────┐
 * │ Name                                      │
 * │ [                                       ] │
 * │ Folder                                    │
 * │ [                              ] [Browse] │
 * │ Commands                                  │
 * │ [ one per line                          ] │
 * │ Group                                     │
 * │ [ Ungrouped                            ▾] │
 * │ Note                                      │
 * │ [                                       ] │
 * │ Still needed: a name, a folder            │ <- why the button below is off
 * │                     [Add script] [Cancel] │
 * └───────────────────────────────────────────┘
 */
public class ScriptDialog {

    public static Optional<ScriptEntry> showAddDialog(Window owner, List<ScriptEntry> existingEntries) {
        return new ScriptDialog(null, existingEntries).show(owner,
                I18n.t("script.add.title"), I18n.t("script.add.button"));
    }

    public static Optional<ScriptEntry> showEditDialog(Window owner, ScriptEntry existingEntry,
                                                       List<ScriptEntry> existingEntries) {
        return new ScriptDialog(existingEntry, existingEntries).show(owner,
                I18n.t("script.edit.title"), I18n.t("button.save"));
    }

    private final ScriptEntry existingEntry; // null = adding
    private final List<ScriptEntry> existingEntries;
    private final TextField nameField = new TextField();
    private final TextField pathField = new TextField();
    private final ComboBox<String> groupField = new ComboBox<>();
    private final TextArea commandsArea = new TextArea();
    private final TextArea noteArea = new TextArea();
    private final Label problemLabel = new Label();

    private ScriptDialog(ScriptEntry existingEntry, List<ScriptEntry> existingEntries) {
        this.existingEntry = existingEntry;
        this.existingEntries = existingEntries;
    }

    private Optional<ScriptEntry> show(Window owner, String title, String action) {
        Dialog<ScriptEntry> dialog = new Dialog<>();
        ButtonType save = DialogButtons.action(action);
        Dialogs.setUp(dialog, owner, title, save, DialogButtons.cancel());
        dialog.getDialogPane().setContent(createForm(owner));
        wireValidation(dialog.getDialogPane().lookupButton(save));
        Platform.runLater(nameField::requestFocus);

        dialog.setResultConverter(btn -> btn == save ? extractScriptEntry() : null);
        return dialog.showAndWait();
    }

    private VBox createForm(Window owner) {
        nameField.setPromptText(I18n.t("script.name.prompt"));
        pathField.setPromptText(I18n.t("script.path.prompt"));
        commandsArea.setPromptText(I18n.t("script.commands.prompt"));
        commandsArea.setPrefRowCount(5);
        commandsArea.getStyleClass().add("code-area");
        noteArea.setPromptText(I18n.t("note.prompt"));
        noteArea.setWrapText(true);
        noteArea.setPrefRowCount(2);

        Button browse = new Button(I18n.t("script.browse"));
        browse.getStyleClass().add("second-button");
        browse.setMinWidth(Button.USE_PREF_SIZE);
        browse.setOnAction(e -> browse(owner));
        HBox.setHgrow(pathField, Priority.ALWAYS);
        HBox pathRow = new HBox(8, pathField, browse);

        // Editable: pick an existing group or type a new one.
        groupField.setEditable(true);
        groupField.setMaxWidth(Double.MAX_VALUE);
        groupField.setPromptText(I18n.t("script.group.prompt"));
        groupField.getItems().addAll(existingEntries.stream()
                .map(ScriptEntry::getGroup)
                .filter(Objects::nonNull)
                .distinct()
                .sorted()
                .toList());

        if (existingEntry != null) {
            nameField.setText(existingEntry.getName());
            pathField.setText(existingEntry.getWorkingDir());
            commandsArea.setText(String.join("\n", existingEntry.getCommands()));
            groupField.setValue(existingEntry.getGroup());
            noteArea.setText(existingEntry.getNote() == null ? "" : existingEntry.getNote());
        }

        problemLabel.getStyleClass().add("form-problem");
        problemLabel.setWrapText(true);

        VBox form = new VBox(14,
                Dialogs.field(I18n.t("script.name"), nameField, null),
                Dialogs.field(I18n.t("script.path"), pathRow, null),
                Dialogs.field(I18n.t("script.commands"), commandsArea, I18n.t("script.commands.hint")),
                Dialogs.field(I18n.t("script.group"), groupField, null),
                Dialogs.field(I18n.t("script.note"), noteArea, null),
                problemLabel);
        form.getStyleClass().add("dialog-form");
        form.setPrefWidth(Constants.SCRIPT_DIALOG_WIDTH);
        return form;
    }

    private void browse(Window owner) {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle(I18n.t("script.browse.title"));
        if (isDirectory(pathField.getText().trim())) {
            chooser.setInitialDirectory(new File(pathField.getText().trim()));
        }
        File dir = chooser.showDialog(owner);
        if (dir != null) {
            pathField.setText(dir.getAbsolutePath());
            if (nameField.getText().isBlank()) {
                nameField.setText(dir.getName());
            }
        }
    }

    /**
     * The button stays off until the name and path are non-empty, the path is a real
     * directory, the name isn't already used by another script (renaming a script to its own
     * current name is fine), and there's at least one non-blank command line - an empty command
     * list would "succeed" having done nothing. The label says which of these is missing.
     */
    private void wireValidation(Node saveButton) {
        Runnable validate = () -> {
            String problem = findProblem();
            problemLabel.setText(problem);
            saveButton.setDisable(!problem.isEmpty());
        };
        nameField.textProperty().addListener((obs, oldVal, newVal) -> validate.run());
        pathField.textProperty().addListener((obs, oldVal, newVal) -> validate.run());
        commandsArea.textProperty().addListener((obs, oldVal, newVal) -> validate.run());
        validate.run();
    }

    private String findProblem() {
        String name = nameField.getText().trim();
        String path = pathField.getText().trim();
        boolean nameTaken = existingEntries.stream().anyMatch(e ->
                e.getName().equals(name) && (existingEntry == null || !e.getId().equals(existingEntry.getId())));
        if (nameTaken) {
            return I18n.t("script.problem.nameTaken");
        }
        if (!path.isEmpty() && !isDirectory(path)) {
            return I18n.t("script.problem.noFolder");
        }
        List<String> missing = new ArrayList<>();
        if (name.isEmpty()) {
            missing.add(I18n.t("script.missing.name"));
        }
        if (path.isEmpty()) {
            missing.add(I18n.t("script.missing.folder"));
        }
        if (commandsArea.getText().isBlank()) {
            missing.add(I18n.t("script.missing.command"));
        }
        return missing.isEmpty() ? "" : I18n.t("script.problem.missing", String.join(", ", missing));
    }

    private static boolean isDirectory(String path) {
        try {
            return !path.isEmpty() && Files.isDirectory(Path.of(path));
        } catch (InvalidPathException e) {
            return false;
        }
    }

    private ScriptEntry extractScriptEntry() {
        String name = nameField.getText().trim();
        String path = pathField.getText().trim();
        // Read the editor directly rather than getValue(), which only reflects committed
        // text and may not have updated yet at the moment the button is clicked.
        String group = groupField.getEditor().getText().trim();
        List<String> commands = new ArrayList<>(commandsArea.getText().lines()
                .map(String::trim)
                .filter(line -> !line.isEmpty())
                .toList());

        // Editing must keep the original id - runs and rows are keyed by it, and minting a new
        // one here would orphan a running process.
        ScriptEntry entry = existingEntry != null
                ? new ScriptEntry(existingEntry.getId(), name, path, commands)
                : new ScriptEntry(name, path, commands);
        entry.setGroup(group.isEmpty() ? null : group);
        entry.setNote(noteArea.getText());
        if (existingEntry != null) {
            entry.setEnv(existingEntry.getEnv()); // not editable here - just don't drop it
        }
        return entry;
    }
}
