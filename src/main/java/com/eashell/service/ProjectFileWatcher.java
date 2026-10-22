package com.eashell.service;

import java.io.IOException;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import static java.nio.file.StandardWatchEventKinds.ENTRY_CREATE;
import static java.nio.file.StandardWatchEventKinds.ENTRY_DELETE;
import static java.nio.file.StandardWatchEventKinds.ENTRY_MODIFY;
import static java.nio.file.StandardWatchEventKinds.OVERFLOW;

/**
 * Tells MainWindow when a linked eashell.json changes on disk - the "live reload".
 *
 * WatchService watches directories, not files, so this registers each linked file's folder
 * and filters events down to the files actually linked. CREATE and DELETE matter as much as
 * MODIFY: many editors and agents save by writing a temp file and renaming it over the
 * original, which arrives as DELETE + CREATE rather than a MODIFY.
 *
 * onChange runs on this class's own daemon thread, and one save typically fires several
 * events - the receiver must hop to the FX thread and debounce (MainWindow does both).
 * No JavaFX here, so the class stays testable without a toolkit.
 */
public class ProjectFileWatcher implements AutoCloseable {
    private final WatchService watchService;
    private final Consumer<Path> onChange;
    private final Map<Path, WatchKey> keysByDir = new HashMap<>();
    private final Map<Path, Set<Path>> filesByDir = new HashMap<>();
    private final Thread thread;

    public ProjectFileWatcher(Consumer<Path> onChange) throws IOException {
        this.watchService = FileSystems.getDefault().newWatchService();
        this.onChange = onChange;
        this.thread = new Thread(this::loop, "eashell-project-watcher");
        this.thread.setDaemon(true);
        this.thread.start();
    }

    /** Starts watching a file. Its folder must exist; the file itself may not (yet). */
    public synchronized void watch(Path file) throws IOException {
        Path abs = file.toAbsolutePath().normalize();
        Path dir = abs.getParent();
        if (!keysByDir.containsKey(dir)) {
            keysByDir.put(dir, dir.register(watchService, ENTRY_CREATE, ENTRY_MODIFY, ENTRY_DELETE));
        }
        filesByDir.computeIfAbsent(dir, d -> new HashSet<>()).add(abs);
    }

    public synchronized void unwatch(Path file) {
        Path abs = file.toAbsolutePath().normalize();
        Path dir = abs.getParent();
        Set<Path> files = filesByDir.get(dir);
        if (files == null) {
            return;
        }
        files.remove(abs);
        if (files.isEmpty()) {
            filesByDir.remove(dir);
            WatchKey key = keysByDir.remove(dir);
            if (key != null) {
                key.cancel();
            }
        }
    }

    private void loop() {
        try {
            while (true) {
                WatchKey key = watchService.take();
                Path dir = (Path) key.watchable();
                Set<Path> changed = new HashSet<>();
                synchronized (this) {
                    Set<Path> watched = filesByDir.getOrDefault(dir, Set.of());
                    for (WatchEvent<?> event : key.pollEvents()) {
                        if (event.kind() == OVERFLOW) {
                            changed.addAll(watched); // events were lost - recheck everything here
                        } else if (event.context() instanceof Path name) {
                            Path file = dir.resolve(name).toAbsolutePath().normalize();
                            if (watched.contains(file)) {
                                changed.add(file);
                            }
                        }
                    }
                }
                changed.forEach(onChange);
                key.reset(); // false once the folder itself is gone - nothing left to watch then
            }
        } catch (InterruptedException | ClosedWatchServiceException e) {
            // close() was called - the thread just ends
        }
    }

    @Override
    public void close() {
        try {
            watchService.close();
        } catch (IOException ignored) {
            // shutting down anyway
        }
        thread.interrupt();
    }
}
