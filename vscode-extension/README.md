# IntelliJ Code Formatter for VS Code

Format code with IntelliJ IDEA's own formatter, without IDE. Your `.editorconfig` (including `ij_*` keys) and
IntelliJ code style give the result IntelliJ would write.

## Features

- **Java, XML, HTML, JSON, YAML and `.properties`**, document or selection
- **`.editorconfig` first**: found from the real file, with `ij_*` keys mapped by IntelliJ's own code style mappers
- **IntelliJ code style XML** (`Project.xml` or an exported scheme) where no `.editorconfig` section matches
- **Per-language switches**, default formatter registration for all supported languages
- Everything runs locally; the formatter jar (about 15 MB) is bundled

## Requirements

**Java 25 or newer.** If `java` on your PATH is older, set `intellijFormatter.javaPath` to a JDK 25.

## Install

From a `.vsix` (GitHub releases, or built with `./gradlew build` in the
[repository](https://github.com/kern0x1b/vscode-intellij-code-formatter)):

```bash
code --install-extension intellij-formatter-<version>.vsix
```

## Usage

- **Format Document**: `Shift+Alt+F` (`Shift+Option+F` on Mac), the context menu, or the command palette.
  `Ctrl+Alt+L` (`Cmd+Alt+L`) runs *Format Document with IntelliJ*.
- **Format Selection**: select lines, `Ctrl+K Ctrl+F` (`Cmd+K Cmd+F`). Whole lines are formatted.
- **Format on save**: use VS Code's own `editor.formatOnSave` (add `"editor.formatOnSaveMode": "modifications"` to
  format only changed lines).

The extension registers itself as the default formatter for the supported languages. If another formatter wins, pick
this one with *Format Document With...* or set it explicitly:

```json
{
  "[java]": { "editor.defaultFormatter": "OleksandrHavrysh.intellij-formatter", "editor.formatOnSave": true }
}
```

## Style

1. A matching `.editorconfig` section: `indent_size`, `indent_style`, `max_line_length` and `ij_<language>_*` keys.
   Files are searched upwards from the document; `root = true` stops the search.
2. `intellijFormatter.codeStylePath`: an IntelliJ code style XML (a relative path is relative to the workspace folder), the base the `.editorconfig` is applied over.
   Export it in IntelliJ: *Settings > Editor > Code Style > gear icon > Export > IntelliJ IDEA code style XML*.
3. Neither: IntelliJ's built-in defaults. This is the one deliberate default: without `codeStylePath` the extension
   passes `--default-style` to the CLI, which otherwise refuses to run without a style.

A `codeStylePath` that points to a missing file is reported as an error, not replaced by the defaults. In an untrusted
workspace `codeStylePath` is ignored. Files of the `properties` language other than `*.properties` (`.editorconfig`,
`.gitconfig`, `.conf`) are left alone.

## Settings

| Setting | Default | Description |
|---|---|---|
| `intellijFormatter.enabled` | `true` | Enable the formatter |
| `intellijFormatter.javaPath` | `java` | Java executable (Java 25 or newer) |
| `intellijFormatter.codeStylePath` | empty | IntelliJ code style XML |
| `intellijFormatter.languages.java` | `true` | Format Java |
| `intellijFormatter.languages.xml` | `true` | Format XML |
| `intellijFormatter.languages.html` | `true` | Format HTML |
| `intellijFormatter.languages.json` | `true` | Format JSON |
| `intellijFormatter.languages.yaml` | `true` | Format YAML |
| `intellijFormatter.languages.properties` | `true` | Format `.properties` |

## Troubleshooting

- **"java: command not found" or "Java 25 or later required"**: set `intellijFormatter.javaPath`.
- **Nothing happens**: open *View > Output > IntelliJ Formatter*; errors are listed there and shown as a message.
- **Output differs from IntelliJ**: check that the `.editorconfig` (or the style XML) is the one the IDE uses.
  The `ij_*` keys are what IntelliJ itself writes to `.editorconfig`.
- Every format starts a JVM (a normal run takes a second or two; a run longer than two minutes is stopped); there is no background process.

## Not supported

Kotlin, Groovy and Gradle files: their formatters are not part of the standalone IntelliJ platform modules.

## Links

[Command line and AI agent integrations](https://github.com/kern0x1b/vscode-intellij-code-formatter) ·
[Issues](https://github.com/kern0x1b/vscode-intellij-code-formatter/issues) · MIT License ·
built on [IntelliJ IDEA Community Edition](https://www.jetbrains.com/idea/) by JetBrains.
