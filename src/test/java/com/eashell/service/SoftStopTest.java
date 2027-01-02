package com.eashell.service;

import com.eashell.util.Constants;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Ctrl+C reaches only programs in another console than the sender's, and Maven's tests usually
 * have one. So the stopping is done by a javaw.exe, which has none, like EAShell.
 */
@EnabledOnOs(OS.WINDOWS)
class SoftStopTest {
    // "Ignore Ctrl+C" is inherited, and some shells start background jobs with it: Maven and
    // everything below it may have it. Here it is switched off again.
    private static final String START_PROBE = """
            $api = Add-Type -PassThru -Namespace EAShell -Name Test -MemberDefinition '
            [DllImport("kernel32.dll")] public static extern bool SetConsoleCtrlHandler(IntPtr handler, bool ignore);'
            [void]$api::SetConsoleCtrlHandler([IntPtr]::Zero, $false)
            & $env:JAVAW -cp $env:PROBE_CLASSES com.eashell.service.SoftStopProbe stop $env:PROBE_FOLDER | Out-Host
            """;

    @TempDir
    Path folder;

    private String work(long closingMillis) {
        return "& '" + Path.of(System.getProperty("java.home"), "bin", "java.exe") + "' -cp '"
                + System.getProperty("java.class.path") + "' com.eashell.service.SoftStopProbe work '"
                + folder + "' " + closingMillis;
    }

    private long stop(String command) throws Exception {
        ProcessBuilder pb = new ProcessBuilder("powershell.exe", "-NoProfile", "-Command",
                "& ([ScriptBlock]::Create($env:START_PROBE))");
        pb.environment().put("START_PROBE", START_PROBE);
        pb.environment().put("JAVAW", Path.of(System.getProperty("java.home"), "bin", "javaw.exe").toString());
        pb.environment().put("PROBE_CLASSES", System.getProperty("java.class.path"));
        pb.environment().put("PROBE_FOLDER", folder.toString());
        pb.environment().put("PROBE_COMMAND", command);
        Process probe = pb.inheritIO().start();
        assertTrue(probe.waitFor(60, TimeUnit.SECONDS));
        long pid = Long.parseLong(Files.readString(folder.resolve("up")));
        assertFalse(ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false), "still running");
        return Long.parseLong(Files.readString(folder.resolve("stopped")));
    }

    @Test
    void aProgramCanSaveItsDataAndTheLineDoesNotGoOn() throws Exception {
        stop(work(1500) + "; echo x > went_on.txt");
        assertTrue(Files.exists(folder.resolve("saved")));
        assertFalse(Files.exists(folder.resolve("went_on.txt")));
    }

    @Test
    void aBatchFileDoesNotKeepUsWaitingForAnAnswer() throws Exception {
        Files.writeString(folder.resolve("run.cmd"), "@echo off\r\npowershell -NoProfile -Command \""
                + work(500) + "\"\r\necho x > went_on.txt\r\n");
        long took = stop(".\\run.cmd");
        assertTrue(Files.exists(folder.resolve("saved")));
        assertFalse(Files.exists(folder.resolve("went_on.txt")));
        assertTrue(took < TimeUnit.SECONDS.toMillis(Constants.SOFT_STOP_TIMEOUT_SECONDS), took + " ms");
    }

    @Test
    void whoeverTakesTooLongIsStoppedAnyway() throws Exception {
        stop(work(60_000));
        assertTrue(Files.exists(folder.resolve("asked")));
        assertFalse(Files.exists(folder.resolve("saved")));
    }
}
