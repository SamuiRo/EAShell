package com.eashell.service;

import com.eashell.util.Constants;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

/**
 * STOPPING A COMMAND: ask first, then make sure
 *
 * 1. The programs are asked to close, the way Ctrl+C does it in a terminal (SIGTERM outside
 *    Windows), and get SOFT_STOP_TIMEOUT_SECONDS to save their data and say goodbye.
 * 2. Whoever is left is destroyed, from the shell down.
 *
 * Windows has no "please close" for a program without a window, only Ctrl+C - and that goes to
 * everybody in the sender's own console. Every command has a hidden console of its own (Java
 * makes one when EAShell itself has none), so a small helper process moves into that console
 * and presses Ctrl+C there. EAShell can't do it itself: it would have to ignore Ctrl+C for that
 * moment, and every script started meanwhile would inherit that.
 */
final class ProcessStopper {
    // Once the program it ran is gone, cmd.exe only waits for an answer to "Terminate batch job
    // (Y/N)?"; conhost.exe is the console itself.
    private static final Set<String> NOTHING_TO_SAVE = Set.of("cmd.exe", "conhost.exe");

    // Prints the ids of everybody who got the Ctrl+C. Prints nothing if EAShell is in that
    // console too (it was started from a terminal) - the Ctrl+C would close it as well.
    private static final String PRESS_CTRL_C = """
            $api = Add-Type -PassThru -Namespace EAShell -Name Native -MemberDefinition '
            [DllImport("kernel32.dll")] public static extern bool FreeConsole();
            [DllImport("kernel32.dll")] public static extern bool AttachConsole(uint pid);
            [DllImport("kernel32.dll")] public static extern uint GetConsoleProcessList(uint[] pids, uint count);
            [DllImport("kernel32.dll")] public static extern bool SetConsoleCtrlHandler(IntPtr handler, bool ignore);
            [DllImport("kernel32.dll")] public static extern bool GenerateConsoleCtrlEvent(uint type, uint group);'
            $out = [Console]::Out
            [void]$api::FreeConsole()
            if (-not $api::AttachConsole(%d)) { exit 1 }
            $pids = New-Object 'uint32[]' 1024
            $count = $api::GetConsoleProcessList($pids, 1024)
            if ($count -eq 0 -or $count -gt 1024 -or $pids -contains %d) { exit 1 }
            [void]$api::SetConsoleCtrlHandler([IntPtr]::Zero, $true)
            if (-not $api::GenerateConsoleCtrlEvent(0, 0)) { exit 1 }
            $out.Write($pids[0..($count - 1)] -join ' ')
            """;

    private ProcessStopper() {}

    /** Blocks until the command and everything it started is gone. Not for the FX thread. */
    static void stop(Process command) {
        List<ProcessHandle> family = familyOf(command);
        try {
            if (Constants.WINDOWS) {
                askWithCtrlC(command.toHandle(), family);
            } else {
                family.forEach(ProcessHandle::destroy); // from the shell down, see destroy()
                waitWhile(() -> family.stream().anyMatch(ProcessHandle::isAlive), () -> false);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            destroy(command, family);
        }
    }

    /** The same without asking. */
    static void destroy(Process command) {
        destroy(command, familyOf(command));
    }

    private static List<ProcessHandle> familyOf(Process command) {
        List<ProcessHandle> family = new ArrayList<>();
        family.add(command.toHandle());
        family.addAll(command.descendants().toList());
        return family;
    }

    private static void askWithCtrlC(ProcessHandle shell, List<ProcessHandle> family) throws InterruptedException {
        // The shell alone has nothing to save: it is just starting, or runs a command of its own.
        if (family.stream().allMatch(p -> p.equals(shell) || hasNothingToSave(p))) {
            return;
        }
        // Ctrl+C makes the shell give up the rest of its line too. But the program may have ended
        // by itself a moment before, and then the next one is already starting. No time for
        // politeness: stopping `npm test; npm run deploy` must not deploy.
        BooleanSupplier goesOn = () -> shell.children().anyMatch(p -> !family.contains(p) && !hasNothingToSave(p));

        Process helper = null;
        try {
            helper = startHelper(shell);
            waitWhile(helper::isAlive, goesOn);
            if (helper.isAlive() || goesOn.getAsBoolean()) {
                return;
            }
            Set<Long> asked = readIds(helper);
            // Programs with a window or a console of their own didn't hear it: no use waiting.
            List<ProcessHandle> closing = family.stream()
                    .filter(p -> asked.contains(p.pid()) && !p.equals(shell) && !hasNothingToSave(p))
                    .toList();
            waitWhile(() -> closing.stream().anyMatch(ProcessHandle::isAlive), goesOn);
        } catch (IOException e) {
            System.err.println("Could not send Ctrl+C: " + e.getMessage()); // then without asking
        } finally {
            if (helper != null) {
                helper.destroyForcibly();
            }
        }
    }

    private static Process startHelper(ProcessHandle shell) throws IOException {
        ProcessBuilder pb = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive",
                "-ExecutionPolicy", "Bypass", "-Command",
                "& ([ScriptBlock]::Create($env:" + Constants.COMMAND_ENV_VAR + "))");
        pb.environment().put(Constants.COMMAND_ENV_VAR,
                PRESS_CTRL_C.formatted(shell.pid(), ProcessHandle.current().pid()));
        pb.redirectError(ProcessBuilder.Redirect.DISCARD);
        return pb.start();
    }

    private static Set<Long> readIds(Process helper) throws IOException {
        String answer = new String(helper.getInputStream().readAllBytes(), StandardCharsets.US_ASCII).strip();
        return answer.matches("\\d+( \\d+)*")
                ? Arrays.stream(answer.split(" ")).map(Long::valueOf).collect(Collectors.toSet())
                : Set.of();
    }

    /** Waits while the first is true and the second isn't, SOFT_STOP_TIMEOUT_SECONDS at most. */
    private static void waitWhile(BooleanSupplier busy, BooleanSupplier unless) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(Constants.SOFT_STOP_TIMEOUT_SECONDS);
        while (busy.getAsBoolean() && !unless.getAsBoolean() && System.nanoTime() < deadline) {
            Thread.sleep(Constants.SOFT_STOP_POLL_MS);
        }
    }

    private static boolean hasNothingToSave(ProcessHandle process) {
        return process.info().command()
                .map(path -> NOTHING_TO_SAVE.contains(Path.of(path).getFileName().toString().toLowerCase()))
                .orElse(false);
    }

    // Destroying only the shell (powershell/sh) would leave its children (node, yt-dlp, dev
    // servers, ...) running and holding ports and files.
    private static void destroy(Process command, List<ProcessHandle> family) {
        // From the top down: a shell that outlives the program it waits for goes on to the next
        // one, and stopping `npm test; npm run deploy` would start the deploy.
        family.forEach(ProcessHandle::destroy);

        try {
            if (!command.waitFor(Constants.PROCESS_STOP_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                command.destroyForcibly();
            }
        } catch (InterruptedException e) {
            command.destroyForcibly();
            Thread.currentThread().interrupt();
        }

        // Listing processes takes a while, and a shell may have started one more meanwhile. Now
        // that the parents are gone nothing new can appear: look again until nobody is left.
        // (Windows still tells a dead parent's children. But its number may belong to somebody
        // else by now, whose children are none of our business.)
        Instant stopped = Instant.now();
        for (int i = 0; i < family.size(); i++) {
            ProcessHandle member = family.get(i);
            if (ProcessHandle.of(member.pid()).filter(now -> !now.equals(member)).isPresent()) {
                continue;
            }
            member.descendants()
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
