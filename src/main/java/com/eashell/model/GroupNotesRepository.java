package com.eashell.model;

import com.eashell.util.Constants;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.TreeMap;

/**
 * Notes for the user's own script groups, in group_notes.json next to eashell_data.json.
 *
 * A separate file because a group isn't an object anywhere - it is just the string in
 * ScriptEntry.group - and eashell_data.json is a bare JSON array that older versions read as
 * such; giving it a wrapper object for this would break downgrades. Keyed by the group name
 * as stored (the "Ungrouped" group, group == null, uses the key ""), so the key doesn't
 * depend on the UI language. Renaming a group by editing its scripts leaves the old note
 * behind under the old name - harmless, and it comes back if the name does.
 *
 * Linked projects' group notes come from their eashell.json instead and are never stored here.
 */
public class GroupNotesRepository {
    public static final String UNGROUPED_KEY = "";

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private final Path file;
    private final Map<String, String> notes = new TreeMap<>();

    public GroupNotesRepository() {
        this(Constants.GROUP_NOTES_FILE);
    }

    // Package-private: lets tests point the repository at a @TempDir.
    GroupNotesRepository(Path file) {
        this.file = file;
        load();
    }

    public static String keyFor(String group) {
        return group == null ? UNGROUPED_KEY : group;
    }

    /** The note for a group (null = Ungrouped), or null if it has none. */
    public String get(String group) {
        return notes.get(keyFor(group));
    }

    /** All notes, keyed like keyFor(). A copy. */
    public Map<String, String> getAll() {
        return new TreeMap<>(notes);
    }

    /** Sets or, for a blank note, removes a group's note, and saves. */
    public void set(String group, String note) {
        if (note == null || note.isBlank()) {
            notes.remove(keyFor(group));
        } else {
            notes.put(keyFor(group), note.strip());
        }
        save();
    }

    private void load() {
        try {
            if (Files.exists(file)) {
                Map<String, String> loaded = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8),
                        new TypeToken<Map<String, String>>(){}.getType());
                if (loaded != null) {
                    loaded.forEach((k, v) -> {
                        if (k != null && v != null && !v.isBlank()) {
                            notes.put(k, v);
                        }
                    });
                }
            }
        } catch (IOException | JsonParseException e) {
            // Notes are a convenience - an unreadable file just means no notes, not a failed start.
            System.err.println("Could not read group notes: " + e.getMessage());
        }
    }

    private void save() {
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            try (BufferedWriter writer = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                GSON.toJson(notes, writer);
            }
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            System.err.println("Error saving group notes: " + e.getMessage());
            e.printStackTrace();
        }
    }
}
