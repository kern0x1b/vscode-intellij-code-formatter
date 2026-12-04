# idea-format

The IntelliJ IDEA code formatter without the IDE. The same engine, the same `.editorconfig` (`ij_*` keys) and
code style, so the output is what IntelliJ itself writes. It formats **Java, XML, HTML, JSON, YAML and
`.properties`**, can format just the lines you changed, and starts as a command, a VS Code extension or an AI agent hook.

[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

```console
$ git diff --relative -U0 | idea-format --check --diff
src/main/java/Order.java:42: formatting differs
$ git diff --relative -U0 | idea-format --diff        # fix exactly those lines
```

## Three ways to use it

| | For | Install | Docs |
|---|---|---|---|
| **Command line** (`cli/`) | terminals, CI, scripts, any editor | [from source or a release archive](#install-the-command-line) | [cli/README.md](cli/README.md) |
| **VS Code extension** (`vscode-extension/`) | format on save, Format Selection | a `.vsix` from the GitHub releases | [vscode-extension/README.md](vscode-extension/README.md) |
| **AI agents and git** (`agents/`) | Claude Code plugin, Codex hook, git pre-commit | `/plugin marketplace add kern0x1b/vscode-intellij-code-formatter` | [agents/README.md](agents/README.md) |

All three run the same jar (about 15 MB), which needs **Java 25** or newer.

### Install the command line

There is no published release with the command line archive yet (v2026.3.1 predates it and has only the jar and the
`.vsix`) and no Homebrew tap. Today the command is installed from a build of this repository:

```bash
./gradlew :cli:releaseArchive    # cli/build/distributions/idea-format-<version>.tar.gz
IDEA_FORMAT_ARCHIVE=cli/build/distributions/idea-format-<version>.tar.gz cli/install.sh   # -> ~/.local/bin/idea-format
```

Once a release carries `idea-format-<version>.tar.gz` and its `.sha256`,
`curl -fsSL https://raw.githubusercontent.com/kern0x1b/vscode-intellij-code-formatter/main/cli/install.sh | bash`
installs the latest one (`IDEA_FORMAT_VERSION` picks another). See [cli/README.md](cli/README.md).

## Why not just the IDE

- The IDE's own formatting code: the modules come from IntelliJ's own Maven artifacts, and the tests compare
  against files IntelliJ produced. On Java the output matched the headless IDE on every file of a one-off comparison;
  JSON and YAML still differ in some cases (see [cli/README.md](cli/README.md)).
- No silent fallbacks: the CLI fails without a style (`--style` or a matching `.editorconfig` section) unless `--default-style` is given.
  One deliberate exception: the VS Code extension passes `--default-style` when no `codeStylePath` is set, so a file
  that no `.editorconfig` section matches is formatted with IntelliJ's defaults (see [vscode-extension/README.md](vscode-extension/README.md#style)).
- Fast enough for a hook: one JVM formats many files and line ranges; a second or two for an edit.

## Repository layout

```
cli/               formatter: Java sources, slim-jar build, idea-format script, install.sh, Homebrew formula
vscode-extension/  VS Code extension (TypeScript); bundles the jar built from cli/
agents/            Claude Code plugin, Codex hook, git pre-commit, examples, tests of the hooks
```

## Build and test

```bash
./gradlew build    # cli/build/libs/idea-format.jar, cli/build/distributions/*.tar.gz, vscode-extension/*.vsix
./gradlew test     # CLI, extension, hook and install-script tests
```

Gradle 8.5 runs on JDK 21 and fetches the JDK 25 the build needs by itself; the extension needs Node.js 20+ with npm.
See [CONTRIBUTING.md](CONTRIBUTING.md).

## More

[CHANGELOG.md](CHANGELOG.md) · [SECURITY.md](SECURITY.md) · [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md) ·
[NOTICE](NOTICE) · [MIT License](LICENSE)

Built on [IntelliJ IDEA Community Edition](https://www.jetbrains.com/idea/) by JetBrains (Apache License 2.0).
