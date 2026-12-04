# Contributing

The repository is a monorepo built by one Gradle wrapper:

| Directory | What | Details |
|---|---|---|
| `cli/` | the formatter (Java), slim jar, `idea-format` script, `install.sh`, Homebrew formula | [cli/README.md](cli/README.md) |
| `vscode-extension/` | VS Code extension (TypeScript); bundles the jar from `cli/` | [vscode-extension/README.md](vscode-extension/README.md) |
| `agents/` | Claude Code plugin, Codex hook, git pre-commit, examples | [agents/README.md](agents/README.md) |

## Setup

```bash
git clone https://github.com/kern0x1b/vscode-intellij-code-formatter.git
cd vscode-intellij-code-formatter
./gradlew build      # jar, release archive and .vsix
./gradlew test       # every test
```

Needs JDK 25 (Gradle downloads one if it is missing), Node.js 20+ with npm for the extension, and `bash` and `jq`
for the hook tests. The first build downloads the IntelliJ platform modules from the JetBrains Maven repository;
no IDE is installed.

Single parts: `./gradlew :cli:test`, `:vscode-extension:test`, `:agents:test`, `:cli:fatJar`,
`:vscode-extension:vsix`. Lint the extension with `cd vscode-extension && npm run lint`.

## Rules of the repository

- **Formatting is the product.** A change to formatting behaviour needs a test that fails without it. The reference
  tests (`cli/src/test/resources/reference`) hold output produced by IntelliJ itself; do not edit them to make a test pass.
- **No silent fallbacks.** A missing style or a broken file is an error with a message and an exit code, not a default.
- **New language construct fails with `NoClassDefFoundError`**: add a file using it to `cli/src/profile/corpus` and
  rebuild (the slim jar keeps only profiled classes).
- **Moving to a new IntelliJ release**: change `intellijBuild` in `gradle.properties`, run `./gradlew build`.
- **The JVM flags** exist in `cli/build.gradle.kts`, `cli/scripts/idea-format` and
  `vscode-extension/src/formatterProcess.ts`; a test fails when they differ.
- **The version** is in `gradle.properties`, `vscode-extension/package.json`, `agents/.claude-plugin/plugin.json` and
  `.claude-plugin/marketplace.json`; a test fails when the first two differ.
- Code, comments and commit messages are in English. Run `.editorconfig`-aware formatting before committing
  (this tool formats its own sources: `git diff -U0 | cli/scripts/idea-format --diff`).

## Pull requests

One fix or feature per pull request; say what changed and why. Update `CHANGELOG.md` (and
`vscode-extension/CHANGELOG.md` when the extension changes) for user-facing changes. CI runs `./gradlew build`.

## Reporting bugs

Open a [GitHub issue](https://github.com/kern0x1b/vscode-intellij-code-formatter/issues/new/choose) with the input,
the `.editorconfig` or style XML, the command, and the actual and expected output. Security problems: [SECURITY.md](SECURITY.md).
