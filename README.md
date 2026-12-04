# idea-format

The IntelliJ IDEA code formatter without the IDE. The same engine, the same `.editorconfig` (`ij_*` keys) and
code style, so the output is what IntelliJ itself writes. It formats **Java, XML, HTML, JSON, YAML and
`.properties`**, can format just the lines you changed, and starts as a command, a VS Code extension or an AI agent hook.

[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)
[![VS Code Marketplace](https://img.shields.io/visual-studio-marketplace/v/OleksandrHavrysh.intellij-formatter?label=VS%20Code%20Marketplace)](https://marketplace.visualstudio.com/items?itemName=OleksandrHavrysh.intellij-formatter)

```console
$ git diff --relative -U0 | idea-format --check --diff
src/main/java/Order.java:42: formatting differs
$ git diff --relative -U0 | idea-format --diff        # fix exactly those lines
```

## Three ways to use it

| | For | Install | Docs |
|---|---|---|---|
| **Command line** (`cli/`) | terminals, CI, scripts, any editor | `curl -fsSL https://raw.githubusercontent.com/kern0x1b/vscode-intellij-code-formatter/main/cli/install.sh \| bash` or Homebrew | [cli/README.md](cli/README.md) |
| **VS Code extension** (`vscode-extension/`) | format on save, Format Selection | `code --install-extension OleksandrHavrysh.intellij-formatter` | [vscode-extension/README.md](vscode-extension/README.md) |
| **AI agents and git** (`agents/`) | Claude Code plugin, Codex hook, git pre-commit | `/plugin marketplace add kern0x1b/vscode-intellij-code-formatter` | [agents/README.md](agents/README.md) |

All three run the same jar (about 15 MB), which needs **Java 25** or newer.

## Why not just the IDE

- Same output as the IDE, not an imitation: the modules come from IntelliJ's own Maven artifacts, and the tests compare
  against files IntelliJ produced.
- No fallbacks: without a style (`--style` or a matching `.editorconfig` section) it fails instead of guessing.
- Fast enough for a hook: one JVM formats many files and line ranges; about one second for an edit.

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
