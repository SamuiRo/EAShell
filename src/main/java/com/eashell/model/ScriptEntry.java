package com.eashell.model;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public class ScriptEntry {
    private String id;
    private String name;
    private String group; // null -> rendered as "Ungrouped"; a pure view concern, not identity
    private String workingDir;
    private List<String> commands;
    private Map<String, String> env; // extra environment variables; null = none
    private String note;             // free-text hint: what it does, when/in which order to run; null = none

    // The eashell.json this script was read from, or null for a script the user created in
    // the app. transient: linked scripts are never written to eashell_data.json - the project
    // file is their only source - and Gson skips transient fields.
    private transient String linkedSource;

    public ScriptEntry(String name, String workingDir, List<String> commands) {
        this(UUID.randomUUID().toString(), name, workingDir, commands);
    }

    public ScriptEntry(String id, String name, String workingDir, List<String> commands) {
        this.id = id;
        this.name = name;
        this.workingDir = workingDir;
        this.commands = commands;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getGroup() {
        return group;
    }

    public void setGroup(String group) {
        this.group = group;
    }

    public String getWorkingDir() {
        return workingDir;
    }

    public void setWorkingDir(String workingDir) {
        this.workingDir = workingDir;
    }

    public List<String> getCommands() {
        return commands;
    }

    public void setCommands(List<String> commands) {
        this.commands = commands;
    }

    public Map<String, String> getEnv() {
        return env;
    }

    public void setEnv(Map<String, String> env) {
        this.env = env;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note == null || note.isBlank() ? null : note.strip();
    }

    /** A field-for-field copy with the same id - for edits that must keep identity (rule 2). */
    public ScriptEntry copy() {
        ScriptEntry c = new ScriptEntry(id, name, workingDir, commands);
        c.group = group;
        c.env = env;
        c.note = note;
        c.linkedSource = linkedSource;
        return c;
    }

    public String getLinkedSource() {
        return linkedSource;
    }

    public void setLinkedSource(String linkedSource) {
        this.linkedSource = linkedSource;
    }

    /** True for scripts read from a linked project's eashell.json - read-only in the app. */
    public boolean isLinked() {
        return linkedSource != null;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        ScriptEntry that = (ScriptEntry) o;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    @Override
    public String toString() {
        return "ScriptEntry{" +
                "id='" + id + '\'' +
                ", name='" + name + '\'' +
                ", group='" + group + '\'' +
                ", workingDir='" + workingDir + '\'' +
                ", commands=" + commands +
                '}';
    }
}
