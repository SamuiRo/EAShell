package com.eashell.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScriptRepositoryTest {

    @Test
    void addPersistsAndReloadsAcrossInstances(@TempDir Path tempDir) {
        Path dataFile = tempDir.resolve("eashell_data.json");
        Path legacyFile = tempDir.resolve("legacy_unused.json");

        ScriptRepository repository = new ScriptRepository(dataFile, legacyFile);
        repository.add(new ScriptEntry("build", "C:\\project", List.of("npm install")));

        assertTrue(Files.exists(dataFile));

        List<ScriptEntry> reloaded = new ScriptRepository(dataFile, legacyFile).getAll();
        assertEquals(1, reloaded.size());
        assertEquals("build", reloaded.get(0).getName());
        assertEquals(List.of("npm install"), reloaded.get(0).getCommands());
    }

    @Test
    void updateAndRemoveArePersisted(@TempDir Path tempDir) {
        Path dataFile = tempDir.resolve("eashell_data.json");
        Path legacyFile = tempDir.resolve("legacy_unused.json");
        ScriptRepository repository = new ScriptRepository(dataFile, legacyFile);

        ScriptEntry original = new ScriptEntry("build", "C:\\a", List.of("npm install"));
        repository.add(original);

        // Mirrors what ScriptDialog does on edit: keep the same id, change the rest.
        ScriptEntry renamed = new ScriptEntry(original.getId(), "build-renamed", "C:\\a", List.of("npm install"));
        repository.update(original, renamed);

        List<ScriptEntry> afterUpdate = new ScriptRepository(dataFile, legacyFile).getAll();
        assertEquals(1, afterUpdate.size());
        assertEquals("build-renamed", afterUpdate.get(0).getName());
        assertEquals(original.getId(), afterUpdate.get(0).getId(), "renaming must preserve the stable id");

        repository.remove(renamed);

        assertTrue(new ScriptRepository(dataFile, legacyFile).getAll().isEmpty());
    }

    @Test
    void idsAreBackfilledAndPersistedForDataSavedBeforeIdsExisted(@TempDir Path tempDir) throws IOException {
        Path dataFile = tempDir.resolve("eashell_data.json");
        Path legacyFile = tempDir.resolve("legacy_unused.json");
        Files.writeString(dataFile,
                "[{\"name\":\"old-script\",\"workingDir\":\"C:\\\\old\",\"commands\":[\"echo hi\"]}]",
                StandardCharsets.UTF_8);

        ScriptRepository repository = new ScriptRepository(dataFile, legacyFile);
        String backfilledId = repository.getAll().get(0).getId();
        assertNotNull(backfilledId);

        // The backfilled id must be written back immediately, not re-generated on every
        // launch - otherwise a running script's id would drift out from under it.
        List<ScriptEntry> reloaded = new ScriptRepository(dataFile, legacyFile).getAll();
        assertEquals(backfilledId, reloaded.get(0).getId());
    }

    @Test
    void missingDataFileStartsEmptyWithoutError(@TempDir Path tempDir) {
        Path dataFile = tempDir.resolve("does-not-exist.json");
        Path legacyFile = tempDir.resolve("legacy_unused.json");

        ScriptRepository repository = new ScriptRepository(dataFile, legacyFile);

        assertTrue(repository.getAll().isEmpty());
        assertFalse(repository.wasDataFileCorrupt());
    }

    @Test
    void corruptDataFileIsBackedUpAndResetToEmpty(@TempDir Path tempDir) throws IOException {
        Path dataFile = tempDir.resolve("eashell_data.json");
        Path legacyFile = tempDir.resolve("legacy_unused.json");
        Files.writeString(dataFile, "{ this is not valid json", StandardCharsets.UTF_8);

        ScriptRepository repository = new ScriptRepository(dataFile, legacyFile);

        assertTrue(repository.wasDataFileCorrupt());
        assertTrue(repository.getAll().isEmpty());

        String backupPath = repository.getCorruptDataFileBackupPath();
        assertNotNull(backupPath);
        assertTrue(Files.exists(Path.of(backupPath)));
        assertFalse(Files.exists(dataFile));
    }

    @Test
    void legacyDataFileIsMigratedOnFirstRun(@TempDir Path tempDir) throws IOException {
        Path dataFile = tempDir.resolve("new-location").resolve("eashell_data.json");
        Path legacyFile = tempDir.resolve("eashell_data.json");
        Files.writeString(legacyFile,
                "[{\"name\":\"legacy-script\",\"workingDir\":\"C:\\\\old\",\"commands\":[\"echo hi\"]}]",
                StandardCharsets.UTF_8);

        ScriptRepository repository = new ScriptRepository(dataFile, legacyFile);

        assertTrue(Files.exists(dataFile));
        assertTrue(Files.exists(legacyFile), "legacy file should be copied, not moved");

        List<ScriptEntry> entries = repository.getAll();
        assertEquals(1, entries.size());
        assertEquals("legacy-script", entries.get(0).getName());
    }

    private static String order(ScriptRepository repository) {
        return repository.getAll().stream()
                .map(e -> e.getName() + (e.getGroup() == null ? "" : ":" + e.getGroup()))
                .collect(Collectors.joining(" "));
    }

    @Test
    void movesWithinAndBetweenGroupsAndKeepsItInTheFile(@TempDir Path folder) {
        Path file = folder.resolve("data.json");
        Path legacy = folder.resolve("none.json");
        ScriptRepository repository = new ScriptRepository(file, legacy);
        for (String name : List.of("a:X", "b", "c:X", "d:X", "e")) {
            ScriptEntry entry = new ScriptEntry(name.substring(0, 1), ".", List.of("echo"));
            entry.setGroup(name.length() > 1 ? name.substring(2) : null);
            repository.add(entry);
        }
        List<ScriptEntry> all = repository.getAll();
        ScriptEntry a = all.get(0);
        ScriptEntry b = all.get(1);
        ScriptEntry d = all.get(3);

        repository.move(d, "X", a);
        assertEquals("d:X a:X b c:X e", order(repository));
        repository.move(d, "X", null);
        assertEquals("a:X b c:X d:X e", order(repository));
        repository.move(b, "X", d);
        assertEquals("a:X c:X b:X d:X e", order(repository));
        repository.move(a, null, null);
        assertEquals("c:X b:X d:X e a", order(repository));
        repository.move(a, "New", null);
        repository.move(a, "New", a);
        assertEquals("c:X b:X d:X e a:New", order(repository));

        assertEquals(order(repository), order(new ScriptRepository(file, legacy)));
        assertEquals(a.getId(), repository.getAll().get(4).getId());
    }
}
