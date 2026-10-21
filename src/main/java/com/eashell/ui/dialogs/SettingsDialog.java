package com.eashell.ui.dialogs;

import com.eashell.model.AppSettings;
import com.eashell.util.Constants;
import com.eashell.util.I18n;
import com.eashell.util.Language;
import com.eashell.util.StyleManager;
import com.eashell.util.Theme;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;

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
 * │ Appearance and behavior                       │
 * ├───────────────────────────────────────────────┤
 * │ Language:           [English              ▾]  │
 * │ Theme:              [Amethyst (default)   ▾]  │
 * │ Console font size:  [12                   ▾]  │
 * │ [x] Wrap long lines in the console            │
 * │ [x] Ask before deleting a script              │
 * │ [x] Remember window size and position         │
 * │ [Reset to defaults]                           │
 * │ Theme, font size and wrapping are previewed.. │
 * ├───────────────────────────────────────────────┤
 * │                              [ OK ] [Cancel]  │
 * └───────────────────────────────────────────────┘
 */
public class SettingsDialog {

    /**
     * @param current   settings in effect now; not modified
     * @param onPreview receives a fresh copy on every visual change while the dialog is open
     * @return the edited settings if OK was clicked, empty on Cancel / close
     */
    public static Optional<AppSettings> show(Window owner, AppSettings current, Consumer<AppSettings> onPreview) {
        Dialog<AppSettings> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle(I18n.t("settings.title"));
        dialog.setHeaderText(I18n.t("settings.header"));

        DialogPane dialogPane = dialog.getDialogPane();
        StyleManager.attachStylesheets(dialogPane); // dialogs don't inherit the main scene's sheets
        dialogPane.getStyleClass().add("app-dialog");
        dialogPane.setPrefWidth(Constants.SETTINGS_DIALOG_WIDTH);
        ButtonType okType = DialogButtons.ok(); // translated - see DialogButtons
        ButtonType cancelType = DialogButtons.cancel();
        dialogPane.getButtonTypes().addAll(okType, cancelType);
        dialogPane.lookupButton(okType).getStyleClass().addAll("btn-large", StyleManager.BTN_ACCENT);
        dialogPane.lookupButton(cancelType).getStyleClass().addAll("btn-large", StyleManager.BTN_NEUTRAL);

        ComboBox<Language> languageBox = new ComboBox<>();
        languageBox.getItems().addAll(Language.values());
        languageBox.setMaxWidth(Double.MAX_VALUE);

        ComboBox<Theme> themeBox = new ComboBox<>();
        themeBox.getItems().addAll(Theme.values());
        themeBox.setMaxWidth(Double.MAX_VALUE);

        ComboBox<Integer> fontBox = new ComboBox<>();
        fontBox.getItems().addAll(Constants.CONSOLE_FONT_SIZES);
        fontBox.setMaxWidth(Double.MAX_VALUE);

        CheckBox wrapBox = new CheckBox(I18n.t("settings.wrap"));
        CheckBox confirmDeleteBox = new CheckBox(I18n.t("settings.confirmDelete"));
        CheckBox rememberWindowBox = new CheckBox(I18n.t("settings.rememberWindow"));

        Form form = new Form(languageBox, themeBox, fontBox, wrapBox, confirmDeleteBox, rememberWindowBox);
        form.load(current);

        Button resetBtn = StyleManager.createSmallButton(I18n.t("settings.reset"), StyleManager.BTN_NEUTRAL);
        resetBtn.setOnAction(e -> {
            // Defaults for everything except the language - resetting a Ukrainian UI back to
            // English would leave the user unable to read the dialog they just used.
            AppSettings defaults = new AppSettings();
            defaults.setLanguage(languageBox.getValue());
            form.load(defaults);
        });

        Label note = new Label(I18n.t("settings.note"));
        note.getStyleClass().add("settings-note");
        note.setWrapText(true);

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(12);
        grid.setPadding(new Insets(20));
        grid.add(StyleManager.createLabel(I18n.t("settings.language")), 0, 0);
        grid.add(languageBox, 1, 0);
        grid.add(StyleManager.createLabel(I18n.t("settings.theme")), 0, 1);
        grid.add(themeBox, 1, 1);
        grid.add(StyleManager.createLabel(I18n.t("settings.fontSize")), 0, 2);
        grid.add(fontBox, 1, 2);
        grid.add(wrapBox, 0, 3, 2, 1);
        grid.add(confirmDeleteBox, 0, 4, 2, 1);
        grid.add(rememberWindowBox, 0, 5, 2, 1);
        grid.add(resetBtn, 0, 6, 2, 1);
        grid.add(note, 0, 7, 2, 1);
        dialogPane.setContent(grid);

        // Live preview - wired after form.load() so the initial fill doesn't fire it.
        Runnable preview = () -> onPreview.accept(form.extract(current));
        themeBox.valueProperty().addListener((obs, o, n) -> preview.run());
        fontBox.valueProperty().addListener((obs, o, n) -> preview.run());
        wrapBox.selectedProperty().addListener((obs, o, n) -> preview.run());

        dialog.setResultConverter(btn -> btn == okType ? form.extract(current) : null);
        return dialog.showAndWait();
    }

    /** The dialog's controls, with conversion to and from AppSettings. */
    private static class Form {
        final ComboBox<Language> languageBox;
        final ComboBox<Theme> themeBox;
        final ComboBox<Integer> fontBox;
        final CheckBox wrapBox;
        final CheckBox confirmDeleteBox;
        final CheckBox rememberWindowBox;

        Form(ComboBox<Language> languageBox, ComboBox<Theme> themeBox, ComboBox<Integer> fontBox,
             CheckBox wrapBox, CheckBox confirmDeleteBox, CheckBox rememberWindowBox) {
            this.languageBox = languageBox;
            this.themeBox = themeBox;
            this.fontBox = fontBox;
            this.wrapBox = wrapBox;
            this.confirmDeleteBox = confirmDeleteBox;
            this.rememberWindowBox = rememberWindowBox;
        }

        void load(AppSettings s) {
            languageBox.setValue(s.getLanguage());
            themeBox.setValue(s.getTheme());
            fontBox.setValue(s.getConsoleFontSize());
            wrapBox.setSelected(s.isWrapConsoleText());
            confirmDeleteBox.setSelected(s.isConfirmDelete());
            rememberWindowBox.setSelected(s.isRememberWindow());
        }

        // Starts from a copy of the original so fields the dialog doesn't edit (window
        // geometry) are carried through untouched.
        AppSettings extract(AppSettings original) {
            AppSettings s = original.copy();
            s.setLanguage(languageBox.getValue());
            s.setTheme(themeBox.getValue());
            s.setConsoleFontSize(fontBox.getValue() != null ? fontBox.getValue() : Constants.DEFAULT_CONSOLE_FONT_SIZE);
            s.setWrapConsoleText(wrapBox.isSelected());
            s.setConfirmDelete(confirmDeleteBox.isSelected());
            s.setRememberWindow(rememberWindowBox.isSelected());
            return s;
        }
    }
}
