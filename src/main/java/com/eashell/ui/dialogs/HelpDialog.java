package com.eashell.ui.dialogs;

import com.eashell.util.Constants;
import com.eashell.util.HelpContent;
import com.eashell.util.I18n;
import com.eashell.util.StyleManager;
import javafx.scene.Node;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.util.List;

/**
 * HELP DIALOG
 *
 * Read-only reference: how to use the app, keyboard shortcuts, known limits, and an About
 * tab with the version and where data is stored. All text comes from {@link HelpContent}.
 *
 * Structure:
 * ┌─ Help ────────────────────────────────────────────────┐
 * │ EAShell - developer script launcher                   │
 * ├───────────────────────────────────────────────────────┤
 * │ [Getting started] [Shortcuts] [Tips & limits] [About] │
 * │ ┌───────────────────────────────────────────────────┐ │
 * │ │ Heading                                           │ │
 * │ │ Paragraph...                         (scrollable) │ │
 * │ └───────────────────────────────────────────────────┘ │
 * ├───────────────────────────────────────────────────────┤
 * │                                             [Close]   │
 * └───────────────────────────────────────────────────────┘
 */
public class HelpDialog {

    public static void show(Window owner) {
        Dialog<Void> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle(I18n.t("help.title"));
        dialog.setHeaderText(I18n.t("help.header"));
        dialog.setResizable(true);

        DialogPane dialogPane = dialog.getDialogPane();
        StyleManager.attachStylesheets(dialogPane); // dialogs don't inherit the main scene's sheets
        dialogPane.getStyleClass().add("app-dialog");
        dialogPane.setPrefSize(Constants.HELP_DIALOG_WIDTH, Constants.HELP_DIALOG_HEIGHT);
        ButtonType closeType = DialogButtons.close(); // translated - see DialogButtons
        dialogPane.getButtonTypes().add(closeType);
        dialogPane.lookupButton(closeType).getStyleClass().addAll("btn-large", StyleManager.BTN_NEUTRAL);

        TabPane tabs = new TabPane(
                tab(I18n.t("help.tab.start"), sections(HelpContent.gettingStarted())),
                tab(I18n.t("help.tab.shortcuts"), shortcuts()),
                tab(I18n.t("help.tab.tips"), sections(HelpContent.tips())),
                tab(I18n.t("help.tab.about"), about()));
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        dialogPane.setContent(tabs);

        dialog.showAndWait();
    }

    private static Tab tab(String title, Node content) {
        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        return new Tab(title, scroll);
    }

    private static VBox sections(List<HelpContent.Section> sections) {
        VBox box = new VBox();
        box.getStyleClass().add("help-content");
        for (HelpContent.Section section : sections) {
            box.getChildren().addAll(heading(section.heading()), text(section.text()));
        }
        return box;
    }

    private static VBox shortcuts() {
        GridPane grid = new GridPane();
        grid.setHgap(24);
        grid.setVgap(10);
        int row = 0;
        for (HelpContent.Row shortcut : HelpContent.shortcuts()) {
            Label keys = new Label(shortcut.label());
            keys.getStyleClass().add("help-key");
            grid.add(keys, 0, row);
            grid.add(text(shortcut.value()), 1, row);
            row++;
        }
        VBox box = new VBox(heading(I18n.t("help.tab.shortcuts")), grid);
        box.getStyleClass().add("help-content");
        return box;
    }

    private static VBox about() {
        GridPane grid = new GridPane();
        grid.setHgap(16);
        grid.setVgap(6);
        // Labels never shrink below their text; the value column takes the remaining width,
        // and a value longer than that (the data folder path) scrolls inside its field.
        ColumnConstraints labelColumn = new ColumnConstraints();
        labelColumn.setMinWidth(Region.USE_PREF_SIZE);
        ColumnConstraints valueColumn = new ColumnConstraints();
        valueColumn.setHgrow(Priority.ALWAYS);
        valueColumn.setFillWidth(true);
        grid.getColumnConstraints().addAll(labelColumn, valueColumn);

        List<HelpContent.Row> rows = HelpContent.aboutRows();
        for (int i = 0; i < rows.size(); i++) {
            grid.add(StyleManager.createLabel(rows.get(i).label() + ":"), 0, i);
            grid.add(infoField(rows.get(i).value()), 1, i);
        }
        VBox box = new VBox(heading(Constants.APP_TITLE), grid);
        box.getStyleClass().add("help-content");
        return box;
    }

    private static Label heading(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("help-heading");
        return label;
    }

    private static Label text(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("help-text");
        label.setWrapText(true);
        return label;
    }

    // A borderless, non-editable TextField rather than a Label, so the user can select and
    // copy the value (the data folder path is the one people actually need to copy).
    private static TextField infoField(String value) {
        TextField field = new TextField(value);
        field.setEditable(false);
        field.getStyleClass().add("info-field");
        field.setPrefColumnCount(20);
        field.setMaxWidth(Double.MAX_VALUE);
        return field;
    }
}
