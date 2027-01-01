# EAShell for AI agents — linked projects (`eashell.json`)

An AI agent working on a project (Claude Code, Cursor, Copilot, …) can hand you its run, test
and seed commands by writing one file, `eashell.json`, in the project's root folder. You link the
project in EAShell once; from then on every change the agent makes to the file shows up in EAShell
immediately, as a group of its own — start the backend and frontend with one click, run the seed,
watch the output of each.

No plugin, no MCP server, no agent configuration: agents already know how to edit files.

## How it works

1. In EAShell: **Add → Link a project** (or Ctrl+L) → pick the project folder. If it has no
   `eashell.json` yet, EAShell offers to create an empty one.
2. Paste the note below into the project's `CLAUDE.md` / `AGENTS.md` / `.cursorrules`.
3. Ask the agent to add commands (or it adds them as it builds the app). The group updates
   within a fraction of a second of each save.

Rules EAShell follows, so this is safe:

- **Nothing runs on its own.** Linking only *shows* the commands; you press Run.
- **Linking is always your action.** A cloned repository that contains an `eashell.json` adds
  nothing until you link it.
- **Read-only in EAShell.** Linked scripts can only be run — the file is the single source, so
  there's nothing to overwrite or merge. Unlinking (the three dots next to the group's name) removes
  the group and leaves the file alone.
- **A broken edit doesn't wipe the group.** If the file is mid-write or has a syntax error, the
  last good version stays on screen with the error shown above it. A single bad entry is skipped
  and reported; the rest still load.
- A script keeps running when the file changes — it's matched by its `name`.

## Format

```json
{
  "$schema": "https://raw.githubusercontent.com/SamuiRo/EAShell/master/docs/eashell.schema.json",
  "group": "Shop App",
  "note": "Start order: 1) API server 2) Seed DB (first run only) 3) Frontend",
  "scripts": [
    { "name": "API server", "cwd": "server", "commands": ["npm run dev"], "env": { "PORT": "3000" } },
    { "name": "Frontend",   "cwd": "client", "commands": ["npx ng serve --port 4200"],
      "note": "Proxies /api to localhost:3000 - start the API server first." },
    { "name": "Seed DB",    "cwd": "server", "commands": ["npm run seed"],
      "note": "Wipes and refills the dev database. Run once after a fresh clone." },
    { "name": "Tests",      "cwd": "server", "commands": ["npm test"] }
  ]
}
```

| Field | Required | Meaning |
| --- | --- | --- |
| `group` | no | Group title in EAShell. Default: the folder's name. |
| `note` | no | Group note, shown when you point at the small page next to the group's name — typically the start order. |
| `scripts[].name` | yes | Unique in the file. It is the script's identity — renaming it makes a new script. |
| `scripts[].cwd` | no | Working directory, relative to the file's folder. Default: the file's folder. |
| `scripts[].commands` | yes | Run one after another, each in a **fresh** shell (PowerShell on Windows, `sh -c` elsewhere). |
| `scripts[].env` | no | Extra environment variables. |
| `scripts[].note` | no | Script note, shown above the script's output — what it does, when to run it. |

The full JSON Schema is [`eashell.schema.json`](eashell.schema.json).

## Note to paste into your project's `CLAUDE.md` / `AGENTS.md`

```markdown
## EAShell commands (eashell.json)

This project's runnable commands live in `eashell.json` in the repository root. The developer
launches them from EAShell, which reloads the file automatically on every save — so whenever you
add or change a way to run, build, test, seed or serve something, update `eashell.json` too.

- Format: `{ "group": "...", "note": "...", "scripts": [ { "name", "cwd", "commands": [...], "env": {...}, "note": "..." } ] }`.
  Keep the `$schema` line: https://raw.githubusercontent.com/SamuiRo/EAShell/master/docs/eashell.schema.json
- One script per thing the developer would start separately: backend dev server, frontend dev
  server, DB seed/migrate, tests, build. Short, clear names ("API server", "Frontend", "Seed DB").
- `cwd` is relative to the repository root (e.g. "server", "client"). Don't use `cd` in commands.
- Each line of `commands` runs in a fresh shell (PowerShell on Windows): `cd` and variables do not
  carry over to the next line. Put long-running commands (servers, watchers) last.
- Use `note` (one or two short sentences) wherever a script's purpose or timing isn't obvious
  from its name, e.g. "Run once after a fresh clone" or "Needs the API server running". Put the
  start order of the whole setup in the top-level `note`. Keep notes current when things change.
- Prefer the project's own scripts (`npm run dev`, `npm run seed`) over long inline commands.
- Use `env` for ports and similar settings, never for secrets — the file is committed.
- `name` must be unique and is the script's identity: don't rename scripts without a reason.
- Keep the file valid JSON (no comments, no trailing commas). Edit it in place; don't delete
  scripts the developer added unless asked.
- EAShell never runs anything by itself — adding a script only makes it available.
```

## Why not MCP?

An MCP server would need configuring in every agent, a running bridge into the open EAShell window,
and would hand agents a "run any command" tool. Writing a file needs none of that and works with
every agent. MCP would only earn its place for a different feature — letting an agent *start*
scripts and *read their console output* — which EAShell doesn't do.
