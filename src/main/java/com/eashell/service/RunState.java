package com.eashell.service;

/** Where a script's latest run stands. Also used for the single commands inside a run. */
public enum RunState {
    /** Not run since EAShell started. For a command: its turn hasn't come yet. */
    IDLE,
    /** Submitted, but every slot of the bounded pool is taken. */
    WAITING,
    RUNNING,
    /** The user asked to stop it; the process may still need a moment to exit. */
    STOPPING,
    /** Every command exited with code 0. */
    SUCCEEDED,
    /** At least one command exited with another code, or could not be started. */
    FAILED,
    STOPPED;

    /** True while there is (or will be) a process behind it. */
    public boolean isActive() {
        return this == WAITING || this == RUNNING || this == STOPPING;
    }
}
