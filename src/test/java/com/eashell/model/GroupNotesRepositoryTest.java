package com.eashell.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class GroupNotesRepositoryTest {

    @TempDir
    Path tempDir;

    private Path file() {
        return tempDir.resolve("group_notes.json");
    }

    @Test
    void setGetAndPersist() {
        GroupNotesRepository repo = new GroupNotesRepository(file());
        repo.set("Web", "  Start API first, then Frontend  ");
        repo.set(null, "Misc tools");

        GroupNotesRepository reloaded = new GroupNotesRepository(file());
        assertEquals("Start API first, then Frontend", reloaded.get("Web"));
        assertEquals("Misc tools", reloaded.get(null), "Ungrouped (null) has its own key");
        assertEquals("Misc tools", reloaded.getAll().get(GroupNotesRepository.UNGROUPED_KEY));
        assertNull(reloaded.get("Other"));
    }

    @Test
    void blankNoteRemovesIt() {
        GroupNotesRepository repo = new GroupNotesRepository(file());
        repo.set("Web", "x");
        repo.set("Web", "   ");
        assertNull(new GroupNotesRepository(file()).get("Web"));
    }

    @Test
    void corruptFileMeansNoNotesNotAFailure() throws Exception {
        Files.writeString(file(), "{ broken", StandardCharsets.UTF_8);
        GroupNotesRepository repo = new GroupNotesRepository(file());
        assertTrue(repo.getAll().isEmpty());
        repo.set("Web", "recovered");
        assertEquals("recovered", new GroupNotesRepository(file()).get("Web"));
    }
}
