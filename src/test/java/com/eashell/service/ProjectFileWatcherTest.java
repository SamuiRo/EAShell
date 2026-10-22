package com.eashell.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class ProjectFileWatcherTest {
    // Generous: WatchService delivery is fast on Windows/Linux but can take seconds elsewhere.
    private static final long TIMEOUT_SECONDS = 10;

    @TempDir
    Path tempDir;

    @Test
    void reportsChangesToWatchedFileOnly() throws Exception {
        Path watched = tempDir.resolve("eashell.json");
        Path other = tempDir.resolve("other.json");
        Files.writeString(watched, "{}");

        LinkedBlockingQueue<Path> events = new LinkedBlockingQueue<>();
        try (ProjectFileWatcher watcher = new ProjectFileWatcher(events::add)) {
            watcher.watch(watched);

            Files.writeString(other, "{}");
            Files.writeString(watched, "{ \"scripts\": [] }");

            Path changed = events.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            assertEquals(watched.toAbsolutePath().normalize(), changed);
            // Drain: whatever else arrives must also be the watched file, never other.json.
            Path more;
            while ((more = events.poll(500, TimeUnit.MILLISECONDS)) != null) {
                assertEquals(watched.toAbsolutePath().normalize(), more);
            }
        }
    }

    @Test
    void reportsAtomicReplaceByRename() throws Exception {
        Path watched = tempDir.resolve("eashell.json");
        Files.writeString(watched, "{}");

        LinkedBlockingQueue<Path> events = new LinkedBlockingQueue<>();
        try (ProjectFileWatcher watcher = new ProjectFileWatcher(events::add)) {
            watcher.watch(watched);

            // How many editors/agents save: write a temp file, then rename it over the original.
            Path tmp = tempDir.resolve("eashell.json.tmp");
            Files.writeString(tmp, "{ \"scripts\": [] }");
            Files.move(tmp, watched, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);

            assertEquals(watched.toAbsolutePath().normalize(), events.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS));
        }
    }

    @Test
    void unwatchStopsEvents() throws Exception {
        Path watched = tempDir.resolve("eashell.json");
        Files.writeString(watched, "{}");

        LinkedBlockingQueue<Path> events = new LinkedBlockingQueue<>();
        try (ProjectFileWatcher watcher = new ProjectFileWatcher(events::add)) {
            watcher.watch(watched);
            watcher.unwatch(watched);
            Files.writeString(watched, "{ \"scripts\": [] }");
            assertNull(events.poll(1, TimeUnit.SECONDS));
        }
    }
}
