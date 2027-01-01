package com.eashell.service;

import com.eashell.model.ScriptEntry;
import javafx.application.Platform;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Runs real commands through a real shell, so it needs a machine where JavaFX can start. */
class ScriptRunTest {
    private static final boolean WINDOWS = System.getProperty("os.name").toLowerCase().contains("windows");

    private static final Instant STARTED = Instant.now();

    @TempDir
    Path folder;

    @BeforeAll
    static void startJavaFx() throws InterruptedException {
        CountDownLatch started = new CountDownLatch(1);
        try {
            Platform.startup(started::countDown);
        } catch (IllegalStateException alreadyRunning) {
            started.countDown();
        } catch (UnsupportedOperationException noDisplay) { // a build server without a screen
            Assumptions.abort("JavaFX needs a display");
        }
        Assumptions.assumeTrue(started.await(10, TimeUnit.SECONDS));
        Platform.setImplicitExit(false);
    }

    @AfterAll
    static void settle() {
        Platform.setImplicitExit(true);
    }

    private static <T> T onFx(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        Platform.runLater(task);
        return task.get(10, TimeUnit.SECONDS);
    }

    private ScriptRun start(String... commands) throws Exception {
        ScriptRun run = new ScriptRun("id");
        ProcessRunner runner = onFx(() -> run.prepare(
                new ScriptEntry("id", "Test", folder.toString(), List.of(commands))));
        Thread thread = new Thread(runner);
        thread.setDaemon(true);
        thread.start();
        return run;
    }

    private static RunState waitFor(ScriptRun run, RunState... wanted) throws Exception {
        long deadline = System.currentTimeMillis() + 20_000;
        while (System.currentTimeMillis() < deadline) {
            RunState state = onFx(run::getState);
            if (List.of(wanted).contains(state)) {
                return state;
            }
            Thread.sleep(50);
        }
        return onFx(run::getState);
    }

    private static String output(ScriptRun run) throws Exception {
        return onFx(() -> String.join("\n",
                run.getConsole().getLines().stream().map(ConsoleLine::text).toList()));
    }

    @Test
    void succeedsWhenEveryCommandExitsWithZero() throws Exception {
        ScriptRun run = start("echo one", "echo two");
        assertEquals(RunState.SUCCEEDED, waitFor(run, RunState.SUCCEEDED, RunState.FAILED));
        assertEquals("one\ntwo", output(run));
    }

    @Test
    void failsWithTheCommandsOwnExitCodeAndStillRunsTheNext() throws Exception {
        ScriptRun run = start(WINDOWS ? "cmd /c exit 3" : "exit 3", "echo after");
        assertEquals(RunState.FAILED, waitFor(run, RunState.SUCCEEDED, RunState.FAILED));
        assertEquals(3, run.failedStep().getExitCode());
        assertEquals(RunState.SUCCEEDED, run.getSteps().get(1).getState());
        assertEquals("after", output(run));
    }

    @Test
    void redirectedErrorOutputAloneIsNotAFailure() throws Exception {
        ScriptRun run = start(WINDOWS ? "cmd /c \"echo careful 1>&2 & exit 0\" 2>&1" : "echo careful 2>&1 >&2",
                WINDOWS ? "cmd /c \"echo careful 1>&2 & exit 4\" 2>&1" : "exit 4");
        assertEquals(RunState.FAILED, waitFor(run, RunState.SUCCEEDED, RunState.FAILED));
        assertEquals(RunState.SUCCEEDED, run.getSteps().get(0).getState());
        assertEquals(4, run.failedStep().getExitCode());
    }

    @Test
    void stoppingLeavesNoProcessBehindAndDoesNotGoOnWithTheLine() throws Exception {
        String wait = WINDOWS ? "ping -n 60 127.0.0.1" : "sleep 60";
        for (int delay = 0; delay < 400; delay += 50) { // also while the shell is starting the program
            ScriptRun run = start(wait + "; echo x > went_on.txt");
            waitFor(run, RunState.RUNNING);
            Thread.sleep(delay);
            onFx(() -> {
                run.stop();
                return null;
            });
            assertEquals(RunState.STOPPED, waitFor(run, RunState.STOPPED));
        }
        Thread.sleep(1000);
        assertEquals(0, ProcessHandle.allProcesses()
                .filter(p -> p.info().command().orElse("").toLowerCase().matches(".*\\b(ping\\.exe|sleep)"))
                .filter(p -> p.info().startInstant().map(t -> t.isAfter(STARTED)).orElse(false))
                .filter(p -> p.parent().isEmpty()) // an orphan: the shell is gone, the program isn't
                .count());
        assertFalse(Files.exists(folder.resolve("went_on.txt")));
    }

    @Test
    void aMissingFolderIsReportedNotSwallowed() throws Exception {
        ScriptRun run = new ScriptRun("id");
        ProcessRunner runner = onFx(() -> run.prepare(
                new ScriptEntry("id", "Test", folder.resolve("nope").toString(), List.of("echo one", "echo two"))));
        runner.run();
        assertEquals(RunState.FAILED, waitFor(run, RunState.FAILED));
        assertNotNull(run.getProblem());
        assertNull(run.failedStep().getExitCode());
        assertEquals(RunState.IDLE, run.getSteps().get(1).getState());
    }

    @Test
    void anUnfinishedPromptIsShownAndCanBeAnswered() throws Exception {
        ScriptRun run = start(WINDOWS
                ? "[Console]::Out.Write('Go on? '); $a = [Console]::In.ReadLine(); echo \"got $a\""
                : "printf 'Go on? '; read a; echo \"got $a\"");
        long deadline = System.currentTimeMillis() + 20_000;
        while (!output(run).equals("Go on? ") && System.currentTimeMillis() < deadline) {
            Thread.sleep(50);
        }
        assertEquals("Go on? ", output(run));
        onFx(() -> {
            run.sendInput("yes");
            return null;
        });
        assertEquals(RunState.SUCCEEDED, waitFor(run, RunState.SUCCEEDED, RunState.FAILED));
        assertEquals("Go on? yes\ngot yes", output(run));
    }

    @Test
    void stoppingEndsTheProcessAndSkipsTheRest() throws Exception {
        ScriptRun run = start(WINDOWS ? "ping -n 60 127.0.0.1" : "sleep 60", "echo never");
        assertEquals(RunState.RUNNING, waitFor(run, RunState.RUNNING));
        long until = System.currentTimeMillis() + 10_000;
        while (ProcessHandle.current().descendants().count() == 0 && System.currentTimeMillis() < until) {
            Thread.sleep(50);
        }
        onFx(() -> {
            run.stop();
            return null;
        });
        assertEquals(RunState.STOPPED, waitFor(run, RunState.STOPPED));
        assertTrue(!output(run).contains("never"));
        assertEquals(RunState.IDLE, run.getSteps().get(1).getState());
    }

    @Test
    void stoppingWhileWaitingNeverStartsIt() throws Exception {
        ScriptRun run = new ScriptRun("id");
        ScriptEntry entry = new ScriptEntry("id", "Test", folder.toString(), List.of("echo one"));
        ProcessRunner first = onFx(() -> run.prepare(entry));
        onFx(() -> {
            run.stop();
            return null;
        });
        assertEquals(RunState.STOPPED, onFx(run::getState));

        ProcessRunner second = onFx(() -> run.prepare(entry));
        first.run(); // its turn in the pool comes late and must not touch the new run
        assertEquals(RunState.WAITING, onFx(run::getState));
        second.run();
        assertEquals(RunState.SUCCEEDED, waitFor(run, RunState.SUCCEEDED, RunState.FAILED));
        assertEquals("one", output(run));
    }
}
