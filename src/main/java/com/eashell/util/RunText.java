package com.eashell.util;

import com.eashell.service.RunState;
import com.eashell.service.ScriptRun;

/** A run put into words: "Running, 4:05", "Failed with code 1 after 3s". */
public final class RunText {

    public static String duration(long millis) {
        long seconds = millis / 1000;
        if (seconds < 60) {
            return I18n.t("time.seconds", String.valueOf(seconds));
        }
        long minutes = seconds / 60;
        return minutes < 60
                ? String.format("%d:%02d", minutes, seconds % 60)
                : String.format("%d:%02d:%02d", minutes / 60, minutes % 60, seconds % 60);
    }

    public static String describe(ScriptRun run) {
        if (run == null) {
            return I18n.t("run.idle");
        }
        String time = duration(run.elapsedMillis());
        switch (run.getState()) {
            case WAITING:
                return I18n.t("run.waiting", String.valueOf(Constants.MAX_CONCURRENT_SCRIPTS));
            case RUNNING:
                return I18n.t("run.running", time);
            case STOPPING:
                return I18n.t("run.stopping");
            case SUCCEEDED:
                return I18n.t("run.succeeded", time);
            case STOPPED:
                return I18n.t("run.stopped", time);
            case FAILED:
                return failure(run) + I18n.t("run.failedAfter", time);
            default:
                return I18n.t("run.idle");
        }
    }

    /** Short form, for the list. */
    public static String failure(ScriptRun run) {
        if (run.getProblem() != null) {
            return I18n.t("run.notStarted");
        }
        ScriptRun.Step step = run.failedStep();
        return I18n.t("run.failed", step == null || step.getExitCode() == null ? "?" : step.getExitCode().toString());
    }

    public static boolean isFinal(RunState state) {
        return state == RunState.SUCCEEDED || state == RunState.FAILED || state == RunState.STOPPED;
    }

    private RunText() {}
}
