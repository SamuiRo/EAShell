package com.eashell.model;

import com.eashell.model.ProjectFile.LinkedProject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ProjectFileTest {

    @TempDir
    Path tempDir;

    private Path write(String json) throws Exception {
        Path project = tempDir.resolve("shop-app");
        Files.createDirectories(project);
        Path file = project.resolve(ProjectFile.FILE_NAME);
        Files.writeString(file, json, StandardCharsets.UTF_8);
        return file;
    }

    @Test
    void readsScriptsWithRelativeCwdEnvAndGroup() throws Exception {
        Path file = write("""
                {
                  "group": "Shop App",
                  "scripts": [
                    { "name": "API server", "cwd": "server", "commands": ["npm run dev"], "env": { "PORT": 3000 } },
                    { "name": "Frontend", "cwd": "client", "commands": ["npx ng serve"] },
                    { "name": "Seed DB", "commands": ["npm run seed", "echo done"] }
                  ]
                }""");

        LinkedProject p = ProjectFile.load(file);

        assertFalse(p.fatal());
        assertTrue(p.problems().isEmpty(), p.problems().toString());
        assertEquals("Shop App", p.group());
        assertEquals(3, p.scripts().size());

        ScriptEntry api = p.scripts().get(0);
        assertEquals("API server", api.getName());
        assertEquals(file.getParent().resolve("server").toString(), api.getWorkingDir());
        assertEquals(Map.of("PORT", "3000"), api.getEnv(), "numbers are accepted as env values");
        assertEquals("Shop App", api.getGroup());
        assertTrue(api.isLinked());

        ScriptEntry seed = p.scripts().get(2);
        assertEquals(file.getParent().toString(), seed.getWorkingDir(), "no cwd = the file's folder");
        assertNull(seed.getEnv());
    }

    @Test
    void readsGroupAndScriptNotes() throws Exception {
        Path file = write("""
                { "note": "Start API server first, then Frontend.",
                  "scripts": [
                    { "name": "Seed DB", "commands": ["npm run seed"], "note": "Run once after a fresh DB." },
                    { "name": "Tests", "commands": ["npm test"], "note": "   " },
                    { "name": "Plain", "commands": ["x"] }
                  ] }""");

        LinkedProject p = ProjectFile.load(file);
        assertEquals("Start API server first, then Frontend.", p.note());
        assertEquals("Run once after a fresh DB.", p.scripts().get(0).getNote());
        assertNull(p.scripts().get(1).getNote(), "a blank note is no note");
        assertNull(p.scripts().get(2).getNote());
    }

    @Test
    void groupDefaultsToFolderName() throws Exception {
        Path file = write("{ \"scripts\": [ { \"name\": \"a\", \"commands\": [\"x\"] } ] }");
        assertEquals("shop-app", ProjectFile.load(file).group());
    }

    @Test
    void idsAreStableAcrossReloadsAndUniquePerName() throws Exception {
        Path file = write("{ \"scripts\": [ { \"name\": \"a\", \"commands\": [\"x\"] }, { \"name\": \"b\", \"commands\": [\"y\"] } ] }");
        LinkedProject first = ProjectFile.load(file);

        // Reorder and change commands: ids follow the name, not the position or content.
        Files.writeString(file, "{ \"scripts\": [ { \"name\": \"b\", \"commands\": [\"z\"] }, { \"name\": \"a\", \"commands\": [\"x\"] } ] }");
        LinkedProject second = ProjectFile.load(file);

        assertEquals(first.scripts().get(0).getId(), second.scripts().get(1).getId());
        assertEquals(first.scripts().get(1).getId(), second.scripts().get(0).getId());
        assertNotEquals(first.scripts().get(0).getId(), first.scripts().get(1).getId());
    }

    @Test
    void badScriptsAreSkippedAndReportedOthersKept() throws Exception {
        Path file = write("""
                { "scripts": [
                    { "name": "ok", "commands": ["x"] },
                    { "commands": ["no name"] },
                    { "name": "empty", "commands": [] },
                    { "name": "ok", "commands": ["duplicate"] },
                    "not an object"
                ] }""");

        LinkedProject p = ProjectFile.load(file);

        assertFalse(p.fatal());
        assertEquals(1, p.scripts().size());
        assertEquals("ok", p.scripts().get(0).getName());
        assertEquals(4, p.problems().size(), p.problems().toString());
    }

    @Test
    void invalidJsonIsFatal() throws Exception {
        LinkedProject p = ProjectFile.load(write("{ \"scripts\": [ "));
        assertTrue(p.fatal());
        assertTrue(p.scripts().isEmpty());
        assertEquals(1, p.problems().size());
    }

    @Test
    void missingScriptsListIsFatal() throws Exception {
        assertTrue(ProjectFile.load(write("{ \"group\": \"x\" }")).fatal());
    }

    @Test
    void missingFileIsFatalNotAnException() {
        LinkedProject p = ProjectFile.load(tempDir.resolve("nowhere").resolve(ProjectFile.FILE_NAME));
        assertTrue(p.fatal());
        assertEquals(1, p.problems().size());
    }

    @Test
    void byteOrderMarkIsTolerated() throws Exception {
        Path file = write("﻿{ \"scripts\": [ { \"name\": \"a\", \"commands\": [\"x\"] } ] }");
        assertEquals(1, ProjectFile.load(file).scripts().size());
    }

    @Test
    void schemaPropertyIsIgnored() throws Exception {
        Path file = write("{ \"$schema\": \"https://example.invalid/s.json\", \"scripts\": [ { \"name\": \"a\", \"commands\": [\"x\"] } ] }");
        LinkedProject p = ProjectFile.load(file);
        assertTrue(p.problems().isEmpty());
        assertEquals(1, p.scripts().size());
    }

    @Test
    void linkedScriptsAreNeverSavedToTheScriptFile() throws Exception {
        Path file = write("{ \"scripts\": [ { \"name\": \"a\", \"commands\": [\"x\"] } ] }");
        ScriptEntry linked = ProjectFile.load(file).scripts().get(0);
        String json = new com.google.gson.Gson().toJson(linked);
        assertFalse(json.contains("linkedSource"), "linkedSource must be transient");
    }
}
