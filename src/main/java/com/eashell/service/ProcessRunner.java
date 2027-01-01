package com.eashell.service;

import com.eashell.model.ScriptEntry;
import com.eashell.util.Constants;
import javafx.application.Platform;

import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Runs one script's commands, one after another, each in a fresh shell, and reports output and
 * progress into a {@link ScriptRun}. Lives on a pool thread; everything it tells the run goes
 * through the FX thread, in order.
 *
 * Output is collected and handed over at most every UI_UPDATE_INTERVAL_MS. The hand-over is
 * scheduled when the first character arrives, not when the next chunk does - otherwise the
 * tail of the output (a "Deploy? (y/n)" prompt above all) would wait for text that never comes.
 */
public class ProcessRunner implements Runnable {
    // $? alone isn't enough: with `2>&1` Windows PowerShell wraps every stderr line of a program
    // in an error record and turns $? false although the program exited with 0.
    // (The quotes are doubled because all of this sits inside a quoted PowerShell string.)
    private static final String EXIT_WITH_CODE =
            "if ($?) { exit 0 } elseif ($LASTEXITCODE) { exit $LASTEXITCODE } "
                    + "elseif ($LASTEXITCODE -eq 0 -and $Error[0].FullyQualifiedErrorId -like ''NativeCommandError*'') "
                    + "{ exit 0 } else { exit 1 }";

    private final ScriptEntry entry;
    private final ScriptRun run;
    private volatile Process process;
    private volatile BufferedWriter writer;
    private volatile boolean running = true;

    private final StringBuilder pending = new StringBuilder(); // guarded by itself
    private boolean flushScheduled = false;                    // guarded by pending

    public ProcessRunner(ScriptEntry entry, ScriptRun run) {
        this.entry = entry;
        this.run = run;
    }

    @Override
    public void run() {
        List<String> commands = entry.getCommands();
        boolean failed = false;
        for (int i = 0; i < commands.size() && running; i++) {
            int index = i;
            report(() -> run.stepStarted(this, index));
            Integer exitCode = null;
            String problem = null;
            try {
                exitCode = execute(commands.get(i));
            } catch (Exception e) {
                problem = String.valueOf(e.getMessage());
                if (e instanceof InterruptedException) { // the window is closing
                    running = false;
                }
            } finally {
                closeWriter();
            }
            failed |= exitCode == null || exitCode != 0;
            Integer code = exitCode;
            String reason = problem;
            report(() -> run.stepFinished(this, index, code, reason));
            if (problem != null) {
                break; // couldn't even be started, so the next commands have nothing to build on
            }
        }
        RunState result = !running ? RunState.STOPPED : failed ? RunState.FAILED : RunState.SUCCEEDED;
        running = false;
        report(() -> run.finish(this, result));
    }

    private int execute(String command) throws IOException, InterruptedException {
        ProcessBuilder pb = new ProcessBuilder();
        pb.directory(new File(entry.getWorkingDir()));

        boolean windows = System.getProperty("os.name").toLowerCase().contains("windows");
        if (windows) {
            // The command itself travels in an environment variable, not on the command
            // line: Java doesn't escape embedded double quotes when it builds the Windows
            // command line, so `echo "hi"` or `git commit -m "msg"` reached PowerShell
            // with its quotes stripped (IMPROVEMENTS item 34). The -Command argument
            // below is a fixed string with no quotes in it. (-EncodedCommand would also
            // avoid the quoting, but with redirected streams PowerShell then emits errors
            // and progress as CLIXML instead of text.)
            //
            // EXIT_WITH_CODE is appended inside the script block, on a line of its own: that is
            // the only place where $? still describes the user's command. Without it PowerShell
            // reports 0 or 1 at best, and a failed `npm test` used to end as a success.
            pb.command("powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass", "-Command",
                    "[Console]::OutputEncoding=[System.Text.Encoding]::UTF8; "
                            + ". ([ScriptBlock]::Create($env:" + Constants.COMMAND_ENV_VAR
                            + " + [Environment]::NewLine + '" + EXIT_WITH_CODE + "'))");
        } else {
            pb.command("sh", "-c", command);
        }

        pb.redirectErrorStream(true);
        pb.environment().put("NO_COLOR", "1");
        pb.environment().put("TERM", "dumb");
        if (entry.getEnv() != null) {
            pb.environment().putAll(entry.getEnv()); // per-script vars win over the defaults above
        }
        if (windows) {
            pb.environment().put(Constants.COMMAND_ENV_VAR, command); // last: can't be overridden
        }

        Process started = pb.start();
        process = started;
        writer = new BufferedWriter(new OutputStreamWriter(started.getOutputStream(), Constants.CONSOLE_CHARSET));
        if (!running) { // stopped between the check in run() and pb.start()
            destroyAndWait(started);
        }

        Thread reader = new Thread(() -> readOutput(started));
        reader.setDaemon(true);
        reader.start();

        int exitCode = started.waitFor();
        reader.join(1000); // a background child may keep the pipe open - don't wait for it
        return exitCode;
    }

    private void readOutput(Process source) {
        try (Reader reader = new InputStreamReader(source.getInputStream(), Constants.CONSOLE_CHARSET)) {
            char[] buffer = new char[Constants.READER_BUFFER_SIZE];
            int count;
            while ((count = reader.read(buffer)) != -1) {
                append(new String(buffer, 0, count));
            }
        } catch (IOException e) {
            if (running) {
                append(System.lineSeparator() + e.getMessage() + System.lineSeparator());
            }
        }
    }

    private void append(String text) {
        synchronized (pending) {
            pending.append(text);
            // The console keeps less than this anyway; don't let a flood eat the memory.
            int excess = pending.length() - Constants.MAX_PENDING_OUTPUT;
            if (excess > 0) {
                pending.delete(0, excess);
            }
            if (flushScheduled) {
                return;
            }
            flushScheduled = true;
        }
        CompletableFuture.delayedExecutor(Constants.UI_UPDATE_INTERVAL_MS, TimeUnit.MILLISECONDS)
                .execute(() -> Platform.runLater(this::flush));
    }

    private void flush() {
        String text;
        synchronized (pending) {
            flushScheduled = false;
            text = pending.toString();
            pending.setLength(0);
        }
        if (!text.isEmpty()) {
            run.output(this, text);
        }
    }

    // Output first, so "command finished" never overtakes the command's last lines.
    private void report(Runnable event) {
        Platform.runLater(() -> {
            flush();
            event.run();
        });
    }

    /**
     * Send a line of text to the running process's stdin (e.g. to answer a prompt).
     * Not every program reads stdin - full-screen TUIs and console-handle-based
     * prompts (like cmd's `pause`) ignore the pipe regardless.
     *
     * @return false if there is no process to receive it
     */
    public boolean sendInput(String line) {
        BufferedWriter currentWriter = writer;
        if (currentWriter == null) {
            return false;
        }
        try {
            currentWriter.write(line);
            currentWriter.write(System.lineSeparator());
            currentWriter.flush(); // without flush the child just hangs waiting for input
            return true;
        } catch (IOException e) {
            append(System.lineSeparator() + e.getMessage() + System.lineSeparator());
            return false;
        }
    }

    private void closeWriter() {
        BufferedWriter currentWriter = writer;
        writer = null;
        if (currentWriter != null) {
            try {
                currentWriter.close();
            } catch (IOException ignored) {
                // the process is gone, and so is the pipe
            }
        }
    }

    /**
     * Stops the process. Every caller runs on the FX thread, but destroying a stubborn process
     * can block for up to PROCESS_STOP_TIMEOUT_SECONDS - so the destroy-and-wait happens on a
     * small thread of its own, and this method returns immediately.
     *
     * That thread is not a daemon on purpose: when the window closes, the JVM has to wait for
     * it. As a daemon it died before it had even listed the children, and a dev server went on
     * running with no window to stop it from.
     */
    public void stop() {
        running = false;
        Process processToStop = process;
        if (processToStop != null && processToStop.isAlive()) {
            Thread stopThread = new Thread(() -> destroyAndWait(processToStop));
            stopThread.setDaemon(false);
            stopThread.start();
        }
    }

    // destroy() only kills the shell (powershell/sh); its children (node, yt-dlp, dev servers,
    // ...) would otherwise keep running and holding ports/files.
    private static void destroyAndWait(Process processToStop) {
        // From the top down: a shell that outlives the program it waits for goes on to the next
        // one, and stopping `npm test; npm run deploy` would start the deploy.
        List<ProcessHandle> family = new ArrayList<>();
        family.add(processToStop.toHandle());
        family.addAll(processToStop.descendants().toList());
        family.forEach(ProcessHandle::destroy);

        try {
            if (!processToStop.waitFor(Constants.PROCESS_STOP_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                processToStop.destroyForcibly();
            }
        } catch (InterruptedException e) {
            processToStop.destroyForcibly();
            Thread.currentThread().interrupt();
        }

        // Listing processes takes a while, and a shell may have started one more meanwhile. Now
        // that the parents are gone nothing new can appear: look again until nobody is left.
        // (Windows still tells a dead parent's children; the time check is there in case its
        // number already belongs to somebody else.)
        Instant stopped = Instant.now();
        for (int i = 0; i < family.size(); i++) {
            family.get(i).descendants()
                    .filter(late -> !family.contains(late))
                    .filter(late -> late.info().startInstant().map(t -> !t.isAfter(stopped)).orElse(false))
                    .toList()
                    .forEach(late -> {
                        late.destroy();
                        family.add(late);
                    });
        }
        family.stream().filter(ProcessHandle::isAlive).forEach(ProcessHandle::destroyForcibly);
    }
}
