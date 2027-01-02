package com.eashell.util;

import com.eashell.service.RunState;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Structure of the Help dialog: which sections and shortcuts appear, in what order. The text
 * itself lives in the translation bundles under help.* keys - this class only assembles it,
 * so HelpDialog stays pure layout. Update this when a feature changes behavior.
 *
 * Methods, not static fields: they run after I18n.setLanguage(), so the text comes out in the
 * chosen language.
 */
public final class HelpContent {

    /** A heading + paragraph pair. */
    public record Section(String heading, String text) {}

    /** A label + value pair (a key combination + what it does, or an About-tab row). */
    public record Row(String label, String value) {}

    public static List<Section> gettingStarted() {
        return List.of(
                section("help.start.create"),
                section("help.start.run"),
                section("help.start.watch"),
                section("help.start.stop")
        );
    }

    /** What the marks in the list mean. */
    public static Map<RunState, String> marks() {
        Map<RunState, String> marks = new LinkedHashMap<>();
        marks.put(RunState.RUNNING, I18n.t("help.mark.running"));
        marks.put(RunState.WAITING, I18n.t("help.mark.waiting", String.valueOf(Constants.MAX_CONCURRENT_SCRIPTS)));
        marks.put(RunState.SUCCEEDED, I18n.t("help.mark.succeeded"));
        marks.put(RunState.FAILED, I18n.t("help.mark.failed"));
        marks.put(RunState.STOPPED, I18n.t("help.mark.stopped"));
        return marks;
    }

    // Keep in sync with MainWindow.registerShortcuts() and ScriptListPanel.
    public static List<Row> shortcuts() {
        return List.of(
                new Row("F5", I18n.t("help.shortcut.run")),
                new Row("Shift+F5", I18n.t("help.shortcut.stop")),
                new Row("Ctrl+F", I18n.t("help.shortcut.find")),
                new Row("Ctrl+N", I18n.t("help.shortcut.newScript")),
                new Row("Ctrl+L", I18n.t("help.shortcut.linkProject")),
                new Row("Ctrl+,", I18n.t("help.shortcut.settings")),
                new Row("F1", I18n.t("help.shortcut.help")),
                new Row("Enter", I18n.t("help.shortcut.list")),
                new Row("Alt+↑ ↓", I18n.t("help.shortcut.move")),
                new Row("F2", I18n.t("help.shortcut.edit")),
                new Row("Delete", I18n.t("help.shortcut.delete")),
                new Row("Enter", I18n.t("help.shortcut.enter"))
        );
    }

    public static List<Section> tips() {
        return List.of(
                section("help.tips.order"),
                section("help.tips.notes"),
                section("help.tips.projects"),
                section("help.tips.shell"),
                section("help.tips.interactive"),
                section("help.tips.colors"),
                new Section(I18n.t("help.tips.console.title"),
                        I18n.t("help.tips.console.text", Constants.MAX_CONSOLE_LINES)),
                section("help.tips.data")
        );
    }

    public static List<Row> aboutRows() {
        return List.of(
                new Row(I18n.t("help.about.version"), AppInfo.version()),
                new Row(I18n.t("help.about.dataFolder"), Constants.DATA_DIR.toString()),
                new Row(I18n.t("help.about.mode"), I18n.t(AppPaths.isPortable()
                        ? "help.about.mode.portable" : "help.about.mode.installed")),
                new Row(I18n.t("help.about.language"), I18n.getLanguage().toString()),
                new Row(I18n.t("help.about.java"),
                        System.getProperty("java.version") + " (" + System.getProperty("java.vendor") + ")"),
                new Row(I18n.t("help.about.javafx"), System.getProperty("javafx.runtime.version", "?")),
                new Row(I18n.t("help.about.os"), System.getProperty("os.name") + " " + System.getProperty("os.version"))
        );
    }

    // "<prefix>.title" + "<prefix>.text"
    private static Section section(String keyPrefix) {
        return new Section(I18n.t(keyPrefix + ".title"), I18n.t(keyPrefix + ".text"));
    }

    private HelpContent() {}
}
