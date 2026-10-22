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
        s.setDividerPosition(0.33);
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
        assertEquals(0.33, loaded.getDividerPosition());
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
    void invalidValuesAreNormalized() throws Exception {
        Files.writeString(settingsFile(),
                "{ \"theme\": \"NO_SUCH_THEME\", \"consoleFontSize\": 99, \"windowWidth\": 5, \"dividerPosition\": 3.0 }",
                StandardCharsets.UTF_8);

        AppSettings s = new SettingsRepository(settingsFile()).load();
        assertEquals(Theme.DEFAULT, s.getTheme());
        assertEquals(Constants.DEFAULT_CONSOLE_FONT_SIZE, s.getConsoleFontSize());
        assertNull(s.getWindowWidth());
        assertNull(s.getDividerPosition());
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
