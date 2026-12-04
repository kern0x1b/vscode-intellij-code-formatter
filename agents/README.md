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

The style is the `.editorconfig` found from the file. A failure (formatter missing, no JDK 25, a file that cannot be
read) is printed to stderr with exit code 2, which the agent shows to the model; nothing falls back silently.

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

Checked once by hand (not part of the tests) with Claude Code 2.1.336: the plugin installed from the local marketplace into an empty config
directory (`claude plugin marketplace add <path>`, `claude plugin install idea-format@idea-format`), then
`claude -p` against a scripted local model API that reads a Java file and edits one line crookedly. With the plugin the
edited line came out formatted and an untouched crooked line stayed; without it the crooked line stayed.

## Codex

Codex edits files with the `apply_patch` tool, so the hook is a `PostToolUse` hook with the matcher `^apply_patch$`
and takes the files from the patch text (`*** Add File:`, `*** Update File:`, `*** Move to:`).

```bash
mkdir -p "${CODEX_HOME:-$HOME/.codex}/hooks" && cp agents/hooks/format-on-edit.sh "${CODEX_HOME:-$HOME/.codex}/hooks/"
# then add codex/hooks.json to $CODEX_HOME/hooks.json (default ~/.codex/hooks.json),
# or the same hook from codex/config.toml to $CODEX_HOME/config.toml: one of the two, not both
```

For one repository use `.codex/hooks.json` in it instead; Codex loads project hooks only from trusted projects.

- A hook that is new or changed is skipped until you review and trust it: open `/hooks` in Codex once.
  `--dangerously-bypass-hook-trust` skips the review for one run (used by the live check below).
- A failure of the hook (exit code 2, message on stderr) **replaces the tool result** the model sees, so the
  agent reads the message instead of "Success. Updated the following files".
- OpenAI calls tool hooks a guardrail, not a complete enforcement boundary; the git pre-commit hook below is the
  safety net.

Source: the hooks page of the Codex documentation (https://learn.chatgpt.com/docs/hooks, formerly
developers.openai.com/codex/hooks), read in full on 2026-12-04. Checked once by hand (not part of the tests) with Codex CLI 0.174.0 (isolated
`CODEX_HOME`, a scripted local model API that answers with an `apply_patch` call, the hook files of this
directory): the changed line was formatted, an untouched crooked line stayed, and a failing formatter put its
message into the tool result.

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
