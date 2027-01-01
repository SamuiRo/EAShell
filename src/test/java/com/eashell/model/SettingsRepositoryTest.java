package com.eashell.model;

import com.eashell.util.Constants;
import com.eashell.util.Language;
import com.eashell.util.Theme;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class SettingsRepositoryTest {

    @TempDir
    Path tempDir;

    private Path settingsFile() {
        return tempDir.resolve("settings.json");
    }

    @Test
    void missingFileGivesDefaults() {
        AppSettings s = new SettingsRepository(settingsFile()).load();

        assertEquals(Theme.DEFAULT, s.getTheme());
        assertEquals(Language.ENGLISH, s.getLanguage());
        assertEquals(Constants.DEFAULT_CONSOLE_FONT_SIZE, s.getConsoleFontSize());
        assertTrue(s.isWrapConsoleText());
        assertTrue(s.isConfirmDelete());
        assertTrue(s.isRememberWindow());
        assertFalse(s.hasWindowGeometry());
    }

    @Test
    void saveThenLoadRoundTrips() {
        SettingsRepository repo = new SettingsRepository(settingsFile());
        AppSettings s = new AppSettings();
        s.setTheme(Theme.DAYLIGHT);
        s.setLanguage(Language.UKRAINIAN);
        s.setConsoleFontSize(16);
        s.setWrapConsoleText(false);
        s.setConfirmDelete(false);
        s.setWindowGeometry(10, 20, 1200, 700);
        s.setWindowMaximized(true);
        s.setListWidth(333.0);
        repo.save(s);

        AppSettings loaded = new SettingsRepository(settingsFile()).load();
        assertEquals(Theme.DAYLIGHT, loaded.getTheme());
        assertEquals(Language.UKRAINIAN, loaded.getLanguage());
        assertEquals(16, loaded.getConsoleFontSize());
        assertFalse(loaded.isWrapConsoleText());
        assertFalse(loaded.isConfirmDelete());
        assertTrue(loaded.hasWindowGeometry());
        assertEquals(1200, loaded.getWindowWidth());
        assertTrue(loaded.isWindowMaximized());
        assertEquals(333.0, loaded.getListWidth());
    }

    @Test
    void partialFileKeepsDefaultsForMissingFields() throws Exception {
        Files.writeString(settingsFile(), "{ \"theme\": \"MIDNIGHT\" }", StandardCharsets.UTF_8);

        AppSettings s = new SettingsRepository(settingsFile()).load();
        assertEquals(Theme.MIDNIGHT, s.getTheme());
        assertTrue(s.isConfirmDelete(), "fields absent from the file must keep their defaults");
        assertEquals(Constants.DEFAULT_CONSOLE_FONT_SIZE, s.getConsoleFontSize());
    }

    @Test
    void settingsOfVersion240AreKept() throws Exception {
        Files.writeString(settingsFile(), "{ \"language\": \"uk\", \"theme\": \"EMERALD\", \"consoleFontSize\": 12, "
                + "\"wrapConsoleText\": false, \"confirmDelete\": false, \"rememberWindow\": true, "
                + "\"linkedProjects\": [\"C:\\\\work\\\\eashell.json\"], \"windowX\": 10.0, \"windowY\": 20.0, "
                + "\"windowWidth\": 700.0, \"windowHeight\": 900.0, \"windowMaximized\": true, \"dividerPosition\": 0.4 }",
                StandardCharsets.UTF_8);

        AppSettings s = new SettingsRepository(settingsFile()).load();
        assertEquals(Language.UKRAINIAN, s.getLanguage());
        assertEquals(Theme.EMERALD, s.getTheme());
        assertEquals(12, s.getConsoleFontSize());
        assertFalse(s.isWrapConsoleText());
        assertFalse(s.isConfirmDelete());
        assertEquals(1, s.getLinkedProjects().size());
        assertTrue(s.isWindowMaximized());
        assertTrue(s.isAnimations()); // new since then, on by default
        assertTrue(s.hasWindowGeometry());
        assertEquals(Constants.MIN_WINDOW_WIDTH, s.getWindowWidth()); // 2.4.0 allowed narrower ones
        assertEquals(900, s.getWindowHeight());
    }

    @Test
    void invalidValuesAreNormalized() throws Exception {
        Files.writeString(settingsFile(),
                "{ \"theme\": \"NO_SUCH_THEME\", \"consoleFontSize\": 99, \"windowWidth\": 5, \"listWidth\": 9000.0 }",
                StandardCharsets.UTF_8);

        AppSettings s = new SettingsRepository(settingsFile()).load();
        assertEquals(Theme.DEFAULT, s.getTheme());
        assertEquals(Constants.DEFAULT_CONSOLE_FONT_SIZE, s.getConsoleFontSize());
        assertNull(s.getWindowWidth());
        assertNull(s.getListWidth());
    }

    @Test
    void corruptFileGivesDefaultsInsteadOfFailing() throws Exception {
        Files.writeString(settingsFile(), "{ not json", StandardCharsets.UTF_8);

        AppSettings s = new SettingsRepository(settingsFile()).load();
        assertEquals(Theme.DEFAULT, s.getTheme());
    }

    @Test
    void linkedProjectsRoundTripAndAreDeduplicated() throws Exception {
        Files.writeString(settingsFile(),
                "{ \"linkedProjects\": [\"C:\\\\a\\\\eashell.json\", \"C:\\\\a\\\\eashell.json\", \"\", \"D:\\\\b\\\\eashell.json\"] }",
                StandardCharsets.UTF_8);

        AppSettings s = new SettingsRepository(settingsFile()).load();
        assertEquals(java.util.List.of("C:\\a\\eashell.json", "D:\\b\\eashell.json"), s.getLinkedProjects());

        AppSettings edited = new AppSettings();
        s.applyPreferencesFrom(edited);
        assertEquals(2, s.getLinkedProjects().size(), "the Settings dialog must not touch linked projects");
    }

    @Test
    void applyPreferencesFromLeavesGeometryAlone() {
        AppSettings target = new AppSettings();
        target.setWindowGeometry(1, 2, 800, 600);

        AppSettings edited = new AppSettings();
        edited.setTheme(Theme.GRAPHITE);
        edited.setConfirmDelete(false);
        target.applyPreferencesFrom(edited);

        assertEquals(Theme.GRAPHITE, target.getTheme());
        assertFalse(target.isConfirmDelete());
        assertEquals(800, target.getWindowWidth());
    }

    @Test
    void themeFromIdIsLenient() {
        assertEquals(Theme.EMERALD, Theme.fromId("emerald"));
        assertEquals(Theme.EMERALD, Theme.fromId(" EMERALD "));
        assertEquals(Theme.DEFAULT, Theme.fromId(null));
        assertEquals(Theme.DEFAULT, Theme.fromId("removed-theme"));
    }

    @Test
    void everyConsoleFontSizeHasACssRule() throws Exception {
        String css;
        try (var in = getClass().getResourceAsStream("/styles/app.css")) {
            css = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        for (int size : Constants.CONSOLE_FONT_SIZES) {
            assertTrue(css.contains("." + Constants.CONSOLE_FONT_CLASS_PREFIX + size + " "),
                    "app.css has no rule for console font size " + size);
        }
    }

    @Test
    void everyThemeStylesheetExists() {
        for (Theme theme : Theme.values()) {
            if (theme.getStylesheet() != null) {
                assertNotNull(getClass().getResource(theme.getStylesheet()), theme + " stylesheet missing");
            }
        }
    }
}
