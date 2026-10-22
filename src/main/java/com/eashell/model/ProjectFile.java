package com.eashell.model;

import com.eashell.util.I18n;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Reads a project's eashell.json - the file an AI agent (or a person) keeps in a project's
 * root so its run/test/seed commands show up in EAShell as a linked, read-only group.
 *
 * Format (full JSON schema: docs/eashell.schema.json):
 * <pre>
 * {
 *   "group": "Shop App",                       optional, default: the folder's name
 *   "note": "Start API server first",          optional, shown as the group's (?) hint
 *   "scripts": [
 *     { "name": "API server",                  required, unique within the file
 *       "cwd": "server",                       optional, relative to this file's folder
 *       "commands": ["npm run dev"],           required, run one after another
 *       "env": { "PORT": "3000" },             optional
 *       "note": "Needs the DB running" }       optional, shown as the card's (?) hint
 *   ]
 * }
 * </pre>
 *
 * Deliberately lenient: one bad script is skipped and reported, not a reason to drop the
 * whole file - an agent mid-edit shouldn't make every other command disappear. Only an
 * unreadable / non-JSON file is "fatal" (MainWindow then keeps showing the last good version).
 *
 * Script ids are derived from (file path, script name), never random: the same script keeps
 * the same id across reloads, so a running script stays attached to its card when the file
 * changes (CLAUDE.md rule 2 - runningProcesses and scriptCards are keyed by id).
 */
public final class ProjectFile {
    public static final String FILE_NAME = "eashell.json";

    /** Result of reading one linked file. problems are already translated, for display. */
    public record LinkedProject(Path file, String group, String note, List<ScriptEntry> scripts,
                                List<String> problems, boolean fatal) {}

    public static LinkedProject load(Path file) {
        Path abs = file.toAbsolutePath().normalize();
        String defaultGroup = abs.getParent() != null && abs.getParent().getFileName() != null
                ? abs.getParent().getFileName().toString()
                : abs.toString();

        String json;
        try {
            json = Files.readString(abs, StandardCharsets.UTF_8);
        } catch (IOException e) {
            String problem = Files.exists(abs)
                    ? I18n.t("project.error.read", e.getMessage())
                    : I18n.t("project.error.missing");
            return new LinkedProject(abs, defaultGroup, null, List.of(), List.of(problem), true);
        }
        if (!json.isEmpty() && json.charAt(0) == '\uFEFF') {
            json = json.substring(1); // tolerate a BOM - some Windows editors write one
        }

        JsonObject root;
        try {
            JsonElement parsed = JsonParser.parseString(json);
            if (!parsed.isJsonObject()) {
                return fatal(abs, defaultGroup, I18n.t("project.error.notObject"));
            }
            root = parsed.getAsJsonObject();
        } catch (JsonParseException e) {
            return fatal(abs, defaultGroup, I18n.t("project.error.json", rootCause(e)));
        }

        String group = stringOrNull(root.get("group"));
        if (group == null || group.isBlank()) {
            group = defaultGroup;
        }

        JsonElement scriptsElement = root.get("scripts");
        if (scriptsElement == null || !scriptsElement.isJsonArray()) {
            return fatal(abs, group, I18n.t("project.error.noScripts"));
        }

        List<ScriptEntry> scripts = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        Set<String> seenNames = new HashSet<>();
        int index = 0;
        for (JsonElement element : scriptsElement.getAsJsonArray()) {
            index++;
            String problem = readScript(element, abs, group, seenNames, scripts);
            if (problem != null) {
                problems.add(I18n.t("project.error.script", index, problem));
            }
        }
        String note = stringOrNull(root.get("note"));
        if (note != null && note.isBlank()) {
            note = null;
        }
        return new LinkedProject(abs, group, note, List.copyOf(scripts), List.copyOf(problems), false);
    }

    /** Stable id for a linked script - see the class comment. Package-private for tests. */
    static String idFor(Path file, String name) {
        // Lower-cased: Windows paths are case-insensitive, and the same file reached as
        // C:\Dev vs c:\dev must not turn into two different ids.
        String key = "eashell.json|" + file.toAbsolutePath().normalize().toString().toLowerCase(Locale.ROOT) + "|" + name;
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)).toString();
    }

    // Returns a problem description, or null if the script was added.
    private static String readScript(JsonElement element, Path file, String group,
                                     Set<String> seenNames, List<ScriptEntry> out) {
        if (!element.isJsonObject()) {
            return I18n.t("project.error.scriptNotObject");
        }
        JsonObject obj = element.getAsJsonObject();

        String name = stringOrNull(obj.get("name"));
        if (name == null || name.isBlank()) {
            return I18n.t("project.error.noName");
        }
        name = name.trim();
        if (!seenNames.add(name)) {
            return I18n.t("project.error.duplicate", name);
        }

        List<String> commands = new ArrayList<>();
        JsonElement commandsElement = obj.get("commands");
        if (commandsElement != null && commandsElement.isJsonArray()) {
            for (JsonElement c : commandsElement.getAsJsonArray()) {
                String command = stringOrNull(c);
                if (command != null && !command.isBlank()) {
                    commands.add(command.trim());
                }
            }
        }
        if (commands.isEmpty()) {
            return I18n.t("project.error.noCommands", name);
        }

        Path folder = file.getParent();
        String cwd = stringOrNull(obj.get("cwd"));
        Path workingDir;
        try {
            workingDir = (cwd == null || cwd.isBlank() ? folder : folder.resolve(cwd.trim())).normalize();
        } catch (InvalidPathException e) {
            return I18n.t("project.error.cwd", name, cwd);
        }

        Map<String, String> env = null;
        JsonElement envElement = obj.get("env");
        if (envElement != null && envElement.isJsonObject()) {
            env = new LinkedHashMap<>();
            for (Map.Entry<String, JsonElement> e : envElement.getAsJsonObject().entrySet()) {
                String value = stringOrNull(e.getValue());
                if (value != null) {
                    env.put(e.getKey(), value);
                }
            }
        }

        ScriptEntry entry = new ScriptEntry(idFor(file, name), name, workingDir.toString(), commands);
        entry.setGroup(group);
        entry.setEnv(env == null || env.isEmpty() ? null : env);
        entry.setNote(stringOrNull(obj.get("note")));
        entry.setLinkedSource(file.toString());
        out.add(entry);
        return null;
    }

    // Strings as-is; numbers/booleans as their text (so "PORT": 3000 works too); else null.
    private static String stringOrNull(JsonElement e) {
        if (e == null || !e.isJsonPrimitive()) {
            return null;
        }
        return e.getAsJsonPrimitive().getAsString();
    }

    private static LinkedProject fatal(Path file, String group, String problem) {
        return new LinkedProject(file, group, null, List.of(), List.of(problem), true);
    }

    private static String rootCause(Throwable t) {
        while (t.getCause() != null) {
            t = t.getCause();
        }
        return t.getMessage();
    }

    private ProjectFile() {}
}
