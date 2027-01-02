package com.eashell.service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/**
 * Not a test itself: the two programs SoftStopTest starts.
 *
 * "stop <folder>" runs %PROBE_COMMAND% the way EAShell does - from a process without a
 * console - and stops it as soon as the program says it is up. "work <folder> <ms>" is such a
 * program: closing takes it that long.
 */
public class SoftStopProbe {
    public static void main(String[] args) throws Exception {
        Path folder = Path.of(args[1]);
        if (args[0].equals("work")) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try {
                    Files.writeString(folder.resolve("asked"), "");
                    Thread.sleep(Long.parseLong(args[2]));
                    Files.writeString(folder.resolve("saved"), "");
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }));
            Files.writeString(folder.resolve("up"), String.valueOf(ProcessHandle.current().pid()));
            Thread.sleep(60_000);
            return;
        }
        Process shell = new ProcessBuilder("powershell.exe", "-NoProfile", "-Command",
                System.getenv("PROBE_COMMAND"))
                .directory(folder.toFile())
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start();
        for (int i = 0; i < 400 && !Files.exists(folder.resolve("up")); i++) {
            Thread.sleep(50);
        }
        Thread.sleep(300);
        long start = System.nanoTime();
        ProcessStopper.stop(shell);
        Files.writeString(folder.resolve("stopped"),
                String.valueOf(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)));
    }
}
