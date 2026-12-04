# idea-format for AI agents and git

AI agents write code that is almost formatted. These integrations run `idea-format` on exactly the lines an agent
changed, using the project's `.editorconfig`, so the agent's edits come out as IntelliJ would write them and the
rest of the file is not touched.

All of them need the `idea-format` command and a JDK 25: see [../cli/README.md](../cli/README.md).
The shared script [hooks/format-on-edit.sh](hooks/format-on-edit.sh) also needs `jq`.

| Integration | Where |
|---|---|
| [Claude Code](#claude-code) | plugin in this directory |
| [Codex](#codex) | [codex/](codex/) |
| [git pre-commit](#git-pre-commit) | [git/pre-commit](git/pre-commit) |
| Instructions for any agent | [examples/AGENTS-snippet.md](examples/AGENTS-snippet.md) |

## The hook: `hooks/format-on-edit.sh`

Reads a PostToolUse event from stdin, takes the edited file from it, and:

- a file tracked by git: formats only the lines that differ from `HEAD` (`git diff -U0 | idea-format --diff`);
- a new or untracked file: formats all of it;
- no difference, or a file of another type: does nothing.

The style is the `.editorconfig` found from the file. A failure (formatter missing, no JDK 25, syntax the formatter
rejects) is printed to stderr with exit code 2, which the agent shows to the model; nothing falls back silently.

| Variable | Meaning |
|---|---|
| `IDEA_FORMAT_BIN` | the `idea-format` command (default: on `PATH`, then `cli/scripts/idea-format` of this repository) |
| `IDEA_FORMAT_JAVA_HOME` | a JDK 25+; otherwise `JAVA_HOME`, `java` on `PATH`, and the usual JDK folders (macOS, Gradle, SDKMAN, `/usr/lib/jvm`) are tried |
| `IDEA_FORMAT_EXTENSIONS` | space separated file extensions to format (default `java`; the CLI also does `xml html json yaml yml properties`) |

## Claude Code

As a plugin (this repository is also a plugin marketplace):

```
/plugin marketplace add kern0x1b/vscode-intellij-code-formatter
/plugin install idea-format
```

It registers a `PostToolUse` hook for `Edit|Write|MultiEdit` ([hooks/hooks.json](hooks/hooks.json)).
Without the plugin, copy `hooks/format-on-edit.sh` to `.claude/hooks/` and merge
[examples/claude-settings.json](examples/claude-settings.json) into `.claude/settings.json`.

## Codex

Codex runs hooks from `hooks.json` or `[hooks]` in `config.toml`, in `~/.codex` or in a trusted project's `.codex`.
Codex edits files with the `apply_patch` tool; the hook takes the files from the patch text
(`*** Add File:`, `*** Update File:`, `*** Move to:`).

```bash
mkdir -p ~/.codex/hooks && cp agents/hooks/format-on-edit.sh ~/.codex/hooks/
# then add codex/hooks.json to ~/.codex/hooks.json, or codex/config.toml to ~/.codex/config.toml
```

Codex only runs hooks you have reviewed and trusted: open `/hooks` in Codex once and trust the new hook.
Based on OpenAI's hooks documentation (https://learn.chatgpt.com/docs/hooks, formerly developers.openai.com/codex/hooks)
as of December 2026. The documentation calls tool hooks a guardrail, not a complete enforcement boundary, and an
`apply_patch` PostToolUse regression was reported for Codex 0.136 (openai/codex#26729): if the hook does not run,
use the git pre-commit hook below as the safety net. Not tested against a live Codex session here; the hook
itself is tested with Codex-shaped payloads.

## git pre-commit

[git/pre-commit](git/pre-commit) fails a commit when a staged **changed line** is not formatted, and names it as
`file:line`. Old unformatted code does not block anything.

```bash
cp agents/git/pre-commit .git/hooks/pre-commit        # or point core.hooksPath at a folder with it
```

For the [pre-commit](https://pre-commit.com) framework see [examples/pre-commit-config.yaml](examples/pre-commit-config.yaml).
Fix with `git diff -U0 --cached | idea-format --diff`, then re-stage.

## Other examples

- [examples/vscode-settings.json](examples/vscode-settings.json): format Java on save with the VS Code extension
- [examples/AGENTS-snippet.md](examples/AGENTS-snippet.md): a paragraph for `AGENTS.md` / `CLAUDE.md` that tells any agent how to run the formatter

## Tests

`./gradlew :agents:test` runs [test/format-on-edit.test.sh](test/format-on-edit.test.sh) against the real jar:
Claude and Codex payloads, line ranges, untracked files, every failure path, and the pre-commit hook.
