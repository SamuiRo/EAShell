package com.eashell.model;

import com.eashell.util.Constants;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Loads/saves {@link AppSettings} as settings.json in the data dir.
 *
 * Deliberately more forgiving than ScriptRepository: settings are cheap to lose, so a missing
 * or unreadable file just means defaults - no corrupt-file backup, no warning dialog. Saving
 * uses the same temp-file + atomic-rename pattern so a crash can't leave a truncated file.
 */
public class SettingsRepository {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private final Path settingsFile;

    public SettingsRepository() {
        this(Constants.SETTINGS_FILE);
    }

    // Package-private: lets tests point the repository at a @TempDir.
    SettingsRepository(Path settingsFile) {
        this.settingsFile = settingsFile;
    }

    public AppSettings load() {
        try {
            if (Files.exists(settingsFile)) {
                String json = Files.readString(settingsFile, StandardCharsets.UTF_8);
                AppSettings loaded = GSON.fromJson(json, AppSettings.class);
                if (loaded != null) {
                    return loaded.normalize();
                }
            }
        } catch (IOException | JsonParseException e) {
            System.err.println("Could not read settings, using defaults: " + e.getMessage());
        }
        return new AppSettings();
    }

    public void save(AppSettings settings) {
        try {
            Files.createDirectories(settingsFile.getParent());
            Path tmp = settingsFile.resolveSibling(settingsFile.getFileName() + ".tmp");
            try (BufferedWriter writer = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                GSON.toJson(settings, writer);
            }
            Files.move(tmp, settingsFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            System.err.println("Error saving settings: " + e.getMessage());
            e.printStackTrace();
        }
    }
}
