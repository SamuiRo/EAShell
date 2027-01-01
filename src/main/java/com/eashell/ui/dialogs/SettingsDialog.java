package com.eashell.ui.dialogs;

import com.eashell.model.AppSettings;
import com.eashell.util.Constants;
import com.eashell.util.I18n;
import com.eashell.util.Language;
import com.eashell.util.Theme;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Dialog;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * SETTINGS DIALOG
 *
 * Edits the user-facing part of {@link AppSettings}. Knows nothing about how settings are
 * applied or stored - MainWindow does both. Visual changes are pushed through onPreview as
 * soon as a control changes, so the user sees the theme / font size / wrapping live; the
 * caller is responsible for reverting them when the dialog is cancelled.
 *
 * Structure:
 * ┌─ Settings ────────────────────────────────────┐
 * │ Theme                                         │
 * │ [▚▚▚▚] [▚▚▚▚] [▚▚▚▚] [▚▚▚▚] [▚▚▚▚]            │ <- small pictures of each theme
 * │ Language               Console font size      │
 * │ [English          ▾]   [13              ▾]    │
 * │ [x] Wrap long lines in the console            │
 * │ [x] Ask before deleting a script              │
 * │ [x] Remember window size and position         │
 * │ [x] Animate the running command               │
 * │ [Reset to defaults]                           │
 * │                             [ Save ] [Cancel] │
 * └───────────────────────────────────────────────┘
 */
public class SettingsDialog {

    /**
     * @param current   settings in effect now; not modified
     * @param onPreview receives a fresh copy on every visual change while the dialog is open
     * @return the edited settings if saved, empty on Cancel / close
     */
    public static Optional<AppSettings> show(Window owner, AppSettings current, Consumer<AppSettings> onPreview) {
        Dialog<AppSettings> dialog = new Dialog<>();
        ButtonType save = DialogButtons.action(I18n.t("button.save"));
        Dialogs.setUp(dialog, owner, I18n.t("settings.title"), save, DialogButtons.cancel());

        Form form = new Form();
        form.load(current);

        Button resetBtn = new Button(I18n.t("settings.reset"));
        resetBtn.getStyleClass().addAll("text-button", "flush");
        resetBtn.setOnAction(e -> {
            // Defaults for everything except the language - resetting a Ukrainian UI back to
            // English would leave the user unable to read the dialog they just used.
            AppSettings defaults = new AppSettings();
            defaults.setLanguage(form.languageBox.getValue());
            form.load(defaults);
        });

        HBox themes = new HBox(10);
        form.themes.getToggles().forEach(toggle -> themes.getChildren().add((ToggleButton) toggle));

        VBox language = Dialogs.field(I18n.t("settings.language"), form.languageBox, I18n.t("settings.language.hint"));
        VBox fontSize = Dialogs.field(I18n.t("settings.fontSize"), form.fontBox, null);
        for (VBox half : new VBox[]{language, fontSize}) {
            HBox.setHgrow(half, Priority.ALWAYS);
            half.setPrefWidth(1); // equal halves
        }

        VBox checks = new VBox(10, form.wrapBox, form.confirmDeleteBox, form.rememberWindowBox, form.animationsBox);
        VBox content = new VBox(20,
                Dialogs.field(I18n.t("settings.theme"), themes, null),
                new HBox(16, language, fontSize),
                checks,
                resetBtn);
        content.getStyleClass().add("dialog-form");
        content.setPrefWidth(Constants.SETTINGS_DIALOG_WIDTH);
        dialog.getDialogPane().setContent(content);

        // Live preview - wired after form.load() so the initial fill doesn't fire it.
        Runnable preview = () -> onPreview.accept(form.extract(current));
        form.themes.selectedToggleProperty().addListener((obs, o, n) -> {
            if (n == null) {
                form.themes.selectToggle(o); // clicking the chosen theme must not unselect it
            } else {
                preview.run();
            }
        });
        form.fontBox.valueProperty().addListener((obs, o, n) -> preview.run());
        form.wrapBox.selectedProperty().addListener((obs, o, n) -> preview.run());

        dialog.setResultConverter(btn -> btn == save ? form.extract(current) : null);
        return dialog.showAndWait();
    }

    /** A miniature of the window in the theme's own colors (app.css: .swatch-<name>). */
    private static ToggleButton swatch(Theme theme) {
        Region list = new Region();
        list.getStyleClass().add("swatch-list");
        Region console = new Region();
        console.getStyleClass().add("swatch-console");
        Region pearl = new Region();
        pearl.getStyleClass().add("swatch-pearl");
        StackPane picture = new StackPane(list, console, pearl);
        picture.getStyleClass().addAll("swatch", "swatch-" + theme.name().toLowerCase(Locale.ROOT));

        ToggleButton button = new ToggleButton(theme.getDisplayName(), picture);
        button.setContentDisplay(ContentDisplay.TOP);
        button.getStyleClass().add("swatch-button");
        button.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(button, Priority.ALWAYS);
        button.setUserData(theme);
        return button;
    }

    /** The dialog's controls, with conversion to and from AppSettings. */
    private static class Form {
        final ComboBox<Language> languageBox = new ComboBox<>();
        final ToggleGroup themes = new ToggleGroup();
        final ComboBox<Integer> fontBox = new ComboBox<>();
        final CheckBox wrapBox = new CheckBox(I18n.t("settings.wrap"));
        final CheckBox confirmDeleteBox = new CheckBox(I18n.t("settings.confirmDelete"));
        final CheckBox rememberWindowBox = new CheckBox(I18n.t("settings.rememberWindow"));
        final CheckBox animationsBox = new CheckBox(I18n.t("settings.animations"));

        Form() {
            languageBox.getItems().addAll(Language.values());
            languageBox.setMaxWidth(Double.MAX_VALUE);
            fontBox.getItems().addAll(Constants.CONSOLE_FONT_SIZES);
            fontBox.setMaxWidth(Double.MAX_VALUE);
            for (Theme theme : Theme.values()) {
                swatch(theme).setToggleGroup(themes);
            }
        }

        void load(AppSettings s) {
            languageBox.setValue(s.getLanguage());
            themes.getToggles().stream().filter(t -> t.getUserData() == s.getTheme())
                    .findFirst().ifPresent(themes::selectToggle);
            fontBox.setValue(s.getConsoleFontSize());
            wrapBox.setSelected(s.isWrapConsoleText());
            confirmDeleteBox.setSelected(s.isConfirmDelete());
            rememberWindowBox.setSelected(s.isRememberWindow());
            animationsBox.setSelected(s.isAnimations());
        }

        // Starts from a copy of the original so fields the dialog doesn't edit (window
        // geometry) are carried through untouched.
        AppSettings extract(AppSettings original) {
            AppSettings s = original.copy();
            s.setLanguage(languageBox.getValue());
            s.setTheme((Theme) themes.getSelectedToggle().getUserData());
            s.setConsoleFontSize(fontBox.getValue() != null ? fontBox.getValue() : Constants.DEFAULT_CONSOLE_FONT_SIZE);
            s.setWrapConsoleText(wrapBox.isSelected());
            s.setConfirmDelete(confirmDeleteBox.isSelected());
            s.setRememberWindow(rememberWindowBox.isSelected());
            s.setAnimations(animationsBox.isSelected());
            return s;
        }
    }
}
