package com.eashell.service;

import com.eashell.model.ScriptEntry;
import javafx.beans.property.ReadOnlyIntegerProperty;
import javafx.beans.property.ReadOnlyIntegerWrapper;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;

import java.util.ArrayList;
import java.util.List;

/**
 * THE LATEST RUN OF ONE SCRIPT - what the list and the script panel show
 *
 * There is exactly one per script id, kept by MainWindow for as long as EAShell is open, so
 * the result and the output of a finished run stay visible until the next one. It holds no
 * widgets: ProcessRunner reports into it, the UI observes it.
 *
 * FX thread only. ProcessRunner hops over before calling in.
 */
public class ScriptRun {

    /** One command of the script. exitCode is null until it exits (or if it never started). */
    public static final class Step {
        private final String command;
        private RunState state = RunState.IDLE;
        private Integer exitCode;
        private long startedAt;
        private long finishedAt;

        private Step(String command) {
            this.command = command;
        }

        public String getCommand() {
            return command;
        }

        public RunState getState() {
            return state;
        }

        public Integer getExitCode() {
            return exitCode;
        }

        public long elapsedMillis() {
            return elapsed(startedAt, finishedAt);
        }
    }

    private final String scriptId;
    private final ConsoleBuffer console = new ConsoleBuffer();
    private final ReadOnlyObjectWrapper<RunState> state = new ReadOnlyObjectWrapper<>(RunState.IDLE);
    private final ReadOnlyIntegerWrapper revision = new ReadOnlyIntegerWrapper(0);

    private ScriptEntry entry; // as it was when started - later edits don't change a running script
    private List<Step> steps = List.of();
    private ProcessRunner runner;
    private String problem;    // why a command could not be started, or null
    private long startedAt;
    private long finishedAt;

    public ScriptRun(String scriptId) {
        this.scriptId = scriptId;
    }

    // === CALLED BY MAINWINDOW ===

    /** Resets everything for a new run and returns the Runnable to submit. */
    public ProcessRunner prepare(ScriptEntry entry) {
        this.entry = entry;
        List<Step> fresh = new ArrayList<>();
        entry.getCommands().forEach(command -> fresh.add(new Step(command)));
        steps = List.copyOf(fresh);
        problem = null;
        startedAt = finishedAt = 0;
        console.clear();
        runner = new ProcessRunner(entry, this);
        change(RunState.WAITING);
        return runner;
    }

    public void stop() {
        if (!isActive() || state.get() == RunState.STOPPING) {
            return;
        }
        boolean waiting = state.get() == RunState.WAITING;
        runner.stop();
        if (waiting) { // nothing was started, so there is nothing to wait for
            finish(runner, RunState.STOPPED);
        } else {
            change(RunState.STOPPING);
        }
    }

    /**
     * Answers the running process's question; shown in the console because it won't echo it.
     *
     * @return false if nobody was there to receive it, e.g. right between two commands
     */
    public boolean sendInput(String line) {
        if (state.get() != RunState.RUNNING || !runner.sendInput(line)) {
            return false;
        }
        console.writeInput(line);
        return true;
    }

    // === CALLED BY PROCESSRUNNER (already on the FX thread) ===
    // Each call names its runner: after a stop-while-waiting and a new start, the old runner
    // still gets its turn in the pool and must not touch the new run.

    void output(ProcessRunner from, String text) {
        if (from == runner) {
            console.write(text);
        }
    }

    void stepStarted(ProcessRunner from, int index) {
        if (from != runner || !isActive()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (index == 0) {
            startedAt = now;
        }
        Step step = steps.get(index);
        step.startedAt = now;
        step.state = RunState.RUNNING;
        change(state.get() == RunState.STOPPING ? RunState.STOPPING : RunState.RUNNING);
    }

    void stepFinished(ProcessRunner from, int index, Integer exitCode, String problem) {
        if (from != runner || !isActive()) {
            return;
        }
        Step step = steps.get(index);
        step.finishedAt = System.currentTimeMillis();
        step.exitCode = exitCode;
        boolean ok = exitCode != null && exitCode == 0;
        step.state = state.get() == RunState.STOPPING ? RunState.STOPPED : ok ? RunState.SUCCEEDED : RunState.FAILED;
        if (problem != null) {
            this.problem = problem;
        }
        change(state.get());
    }

    void finish(ProcessRunner from, RunState result) {
        if (from != runner || !isActive()) {
            return;
        }
        finishedAt = System.currentTimeMillis();
        change(result);
    }

    // === READ BY THE UI ===

    public String getScriptId() {
        return scriptId;
    }

    public ScriptEntry getEntry() {
        return entry;
    }

    public ConsoleBuffer getConsole() {
        return console;
    }

    public List<Step> getSteps() {
        return steps;
    }

    public RunState getState() {
        return state.get();
    }

    public ReadOnlyObjectProperty<RunState> stateProperty() {
        return state.getReadOnlyProperty();
    }

    /** Changes on every event of the run, including the ones that leave the state as it is. */
    public ReadOnlyIntegerProperty revisionProperty() {
        return revision.getReadOnlyProperty();
    }

    public boolean isActive() {
        return state.get().isActive();
    }

    public String getProblem() {
        return problem;
    }

    public long elapsedMillis() {
        return elapsed(startedAt, finishedAt);
    }

    /** The command being executed right now, or null. */
    public Step currentStep() {
        return steps.stream().filter(s -> s.state == RunState.RUNNING).findFirst().orElse(null);
    }

    /** The first command that failed, or null. */
    public Step failedStep() {
        return steps.stream().filter(s -> s.state == RunState.FAILED).findFirst().orElse(null);
    }

    private void change(RunState next) {
        state.set(next);
        revision.set(revision.get() + 1);
    }

    private static long elapsed(long from, long to) {
        return from == 0 ? 0 : (to == 0 ? System.currentTimeMillis() : to) - from;
    }
}
