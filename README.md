# IntelliJ IDEA Code Formatter (Standalone)

[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)
[![VS Code Marketplace](https://img.shields.io/visual-studio-marketplace/v/OleksandrHavrysh.intellij-formatter?label=VS%20Code%20Marketplace)](https://marketplace.visualstudio.com/items?itemName=OleksandrHavrysh.intellij-formatter)

A standalone code formatter that leverages IntelliJ IDEA's powerful formatting engine without requiring a full IDE installation. Format Java, Kotlin, XML, JSON, YAML, Groovy, and Properties files from the command line with IntelliJ's high-quality code style.

**Looking for the VS Code extension?** See [`vscode-extension/README.md`](vscode-extension/README.md) or install it directly from the [VS Code Marketplace](https://marketplace.visualstudio.com/items?itemName=OleksandrHavrysh.intellij-formatter). This root README covers the underlying standalone/CLI formatter and how to build it from source.

## Features

- **Multiple File Types**: Java, Kotlin, Groovy, XML, HTML, JSON, YAML, Properties
- **Precise Formatting**: Uses IntelliJ IDEA's native formatting engine for identical results
- **Line Range Formatting**: Format specific lines instead of entire files
- **Custom Code Styles**: Load IntelliJ code style configurations exported from the IDE
- **Headless Operation**: No GUI required, perfect for CI/CD pipelines
- **Self-Contained**: Single fat JAR with all dependencies bundled
- **Automatic Setup**: Gradle handles IntelliJ IDEA download and configuration

## Supported File Types

| Type       | Extensions                                          |
|------------|-----------------------------------------------------|
| Java       | `.java`                                             |
| XML        | `.xml`, `.xsd`, `.xsl`, `.xslt`, `.wsdl`, `.fxml`, `.pom` |
| HTML       | `.html`, `.htm`, `.xhtml`                           |
| JSON       | `.json`                                             |
| YAML       | `.yaml`, `.yml`                                     |
| Properties | `.properties`                                       |

## Requirements

- **Java 25** or higher (IntelliJ 2026.3 classes are Java 25 bytecode)
- Gradle wrapper included; the build downloads the IntelliJ platform modules from the JetBrains Maven repository

## IntelliJ version

The engine version is one property in `gradle.properties`:

```properties
intellijBuild=263.8311.190   # IntelliJ IDEA 2026.3.1
```

The build depends on the platform modules (`com.jetbrains.intellij.platform:*`, `com.jetbrains.intellij.java:*`, ...)
from `https://www.jetbrains.com/intellij-repository/releases`. No IDE distribution is downloaded.
To move to a new release change the property and run `./gradlew fatJar test`; the class profile below is
regenerated automatically.

Kotlin and Groovy are not supported: their formatters are not published as separate platform modules.

## Quick Start

```bash
git clone https://github.com/kern0x1b/vscode-intellij-code-formatter.git
cd vscode-intellij-code-formatter
./gradlew fatJar            # build/libs/vscode-idea-code-formatter.jar (about 15 MB)
```

### Command line

```bash
# Format files in place; .editorconfig (ij_* keys) is looked up from each file upwards
./scripts/idea-format src/A.java src/B.java

# Per-file line ranges (1-based)
./scripts/idea-format Foo.java:10-20,30-35 Bar.java:5-9

# Check only: nothing is written, every difference is printed as file:line, exit code 1 if any
./scripts/idea-format --check src/A.java

# Format / check only the changed lines
git diff --relative -U0 | ./scripts/idea-format --diff
git diff --relative -U0 | ./scripts/idea-format --check --diff

# Explicit IntelliJ code style XML (Project.xml or an exported scheme)
./scripts/idea-format --style my-codestyle.xml src/A.java
```

Exit codes: `0` success, `1` `--check` found differences, `2` error (bad arguments, unreadable file or style,
unsupported file type, no style).

There is no silent fallback: without a style the run fails. A style is either `--style <xml>` or an
`.editorconfig` section that matches the file. Pass `--default-style` to use IntelliJ's built-in defaults
explicitly, and `--no-editorconfig` to ignore `.editorconfig` files. `--editorconfig-for <path>` searches
`.editorconfig` upwards from another path, for a temporary copy of a real file (one file per run).

### .editorconfig

Sections are matched by their glob, nested files override parent files, `root = true` stops the search and
`unset` removes a value. Standard keys (`indent_size`, `tab_width`, `indent_style`, `max_line_length`) apply to
every language; `ij_<language>_*` and `ij_any_*` keys are applied through IntelliJ's own code style property
mappers, so they mean what they mean in the IDE. `--verbose` lists `ij_*` keys that no supported language reads.
When `--style` and `.editorconfig` are both present, `.editorconfig` is applied on top of the XML, as in the IDE.

Or run directly with Java:

```bash
java --add-opens java.base/java.lang=ALL-UNNAMED \
     --add-opens java.base/java.lang.reflect=ALL-UNNAMED \
     --add-opens java.base/java.io=ALL-UNNAMED \
     --add-opens java.base/java.util=ALL-UNNAMED \
     --add-opens java.desktop/java.awt=ALL-UNNAMED \
     --add-opens java.desktop/sun.awt=ALL-UNNAMED \
     --add-opens java.desktop/javax.swing=ALL-UNNAMED \
     -Djava.awt.headless=true \
     -jar build/libs/vscode-idea-code-formatter.jar --check src/A.java
```

## Size

`fatJar` packs only the classes a formatting run loads. `./gradlew profileClasses` formats the files in
`src/profile` (a sample of each language, 55 Java files from intellij-community, line ranges, an XML style) with
`-Xlog:class+load`; the jar then contains exactly those classes plus the complete language packages
(PSI, formatting, `java`, `json`, `yaml`, `xml`), so unseen constructs still format. If a new construct fails with
`NoClassDefFoundError`, add a file using it to `src/profile/corpus` and rebuild.

## Tests

`./gradlew test` runs, among others, the reference test: `src/test/resources/reference` holds inputs and the
output IntelliJ itself produces (fixtures from the intellij-community test data, see its README), with default
settings and with `ij_*` keys from `.editorconfig`. Other tests check that a missing or broken style fails
instead of formatting with defaults.

## Programmatic Usage

Use the formatter as a library in your Java applications:

```java
import com.intellij.formatter.core.StandaloneFormatter;
import com.intellij.formatter.core.FormattingException;
import com.intellij.formatter.core.CodeStyleLoadException;
import com.intellij.formatter.config.CodeStyleLoader;

public class Example {
    public static void main(String[] args) throws FormattingException, CodeStyleLoadException {
        // Load a code style first; formatting without one uses IntelliJ's defaults
        CodeStyleLoader.loadFromFile("/path/to/code-style.xml");

        // Format Java code
        String javaCode = "public class Test{void method(){}}";
        String formattedJava = StandaloneFormatter.formatCode(javaCode, "Test.java");

        // Format XML
        String xml = "<root><child>text</child></root>";
        String formattedXml = StandaloneFormatter.formatCode(xml, "config.xml");

        // Format JSON
        String json = "{\"name\":\"test\",\"value\":123}";
        String formattedJson = StandaloneFormatter.formatCode(json, "data.json");

        // Format specific lines (1-based, inclusive)
        String rangeFormatted = StandaloneFormatter.formatCodeRange(
            javaCode, "Test.java", 1, 5);
    }
}
```

## Building

### Available Gradle Tasks

| Task             | Description                                              |
|------------------|----------------------------------------------------------|
| `build`          | Build JAR and VSCode extension                           |
| `profileClasses` | Record the classes a formatting run loads                |
| `fatJar`         | Create the slim jar (runs `profileClasses`)              |
| `test`           | Unit and reference tests                                 |
| `buildVscode`    | Build VSCode extension only                              |
| `vscodePackage`  | Package VSCode extension as .vsix                        |
| `run`            | Run the formatter (use `--args` for options)             |

### Build Examples

```bash
./gradlew fatJar
./gradlew test
./gradlew run --args="--check --default-style path/to/MyClass.java"
```

## Project Architecture

```
vscode-intellij-code-formatter/
├── build.gradle.kts              # Build configuration (IntelliJ build property, slim jar)
├── src/main/java/
│   └── com/intellij/formatter/
│       ├── JetbrainsFormatterApplication.java  # CLI entry point
│       ├── bootstrap/
│       │   ├── FormatterBootstrap.java         # IntelliJ Platform initialization
│       │   ├── HeadlessMockApplication.java    # Headless application mock
│       │   └── SilentLogger.java               # Log suppression
│       ├── config/
│       │   ├── CodeStyleLoader.java            # Code style XML loading
│       │   ├── EditorConfigFile.java           # .editorconfig lookup and globs
│       │   └── EditorConfigStyle.java          # ij_* keys to code style settings
│       ├── cli/                                # Multi-file CLI, --check, --diff
│       ├── core/
│       │   ├── StandaloneFormatter.java        # Main formatting API
│       │   ├── FormattingException.java        # Formatting errors
│       │   └── CodeStyleLoadException.java     # Config loading errors
│       └── services/                           # IntelliJ service implementations
│           ├── codestyle/                      # Code style providers
│           ├── document/                       # Document management
│           ├── filetype/                       # File type detection
│           ├── formatting/                     # Formatting services
│           ├── project/                        # Project services
│           └── psi/                            # PSI (code model) services
├── scripts/
│   └── idea-format                             # Shell wrapper script
├── vscode-extension/                           # VSCode extension source
└── src/profile/                                # Inputs that decide which classes the jar keeps
```

## How It Works

The formatter creates a minimal IntelliJ Platform environment that runs headlessly:

1. **Bootstrap**: Initializes a mock IntelliJ application with minimal required services
2. **PSI Parsing**: Uses IntelliJ's Program Structure Interface (PSI) to parse source code
3. **Code Style**: Applies configured code style settings via `CodeStyleManager`
4. **Formatting**: Executes IntelliJ's formatting model to produce formatted output

This approach ensures **identical formatting results** to IntelliJ IDEA while running without a GUI.

## VSCode Integration

A ready-to-use VSCode extension is built automatically via `./gradlew build`
(output: `vscode-extension/intellij-formatter-2025.3.2.vsix`). See
[vscode-extension/README.md](vscode-extension/README.md) for install steps,
features, and configuration — this section only covers wiring the standalone
JAR into VS Code manually, without the extension.

### Manual Integration with Tasks

Create `.vscode/tasks.json`:

```json
{
  "version": "2.0.0",
  "tasks": [
    {
      "label": "Format with IntelliJ",
      "type": "shell",
      "command": "java",
      "args": [
        "--add-opens", "java.base/java.lang=ALL-UNNAMED",
        "--add-opens", "java.base/java.lang.reflect=ALL-UNNAMED",
        "--add-opens", "java.base/java.io=ALL-UNNAMED",
        "--add-opens", "java.base/java.util=ALL-UNNAMED",
        "-jar", "${workspaceFolder}/build/libs/vscode-idea-code-formatter.jar",
        "${file}"
      ],
      "problemMatcher": []
    }
  ]
}
```

## CI/CD Integration

Example GitHub Actions workflow:

```yaml
- name: Setup Java
  uses: actions/setup-java@v3
  with:
    java-version: '17'
    distribution: 'temurin'

- name: Format Code
  run: |
    java --add-opens java.base/java.lang=ALL-UNNAMED \
         --add-opens java.base/java.lang.reflect=ALL-UNNAMED \
         --add-opens java.base/java.io=ALL-UNNAMED \
         --add-opens java.base/java.util=ALL-UNNAMED \
         -jar vscode-idea-code-formatter.jar src/main/java/MyClass.java
```

## Troubleshooting

### Common Issues

| Issue | Solution |
|-------|----------|
| `OutOfMemoryError` | Increase heap: `-Xmx2g` |
| `IllegalAccessError` | Ensure all `--add-opens` flags are present |
| `FileNotFoundException` for JAR | Run `./gradlew build` first |

### Debug Mode

Enable verbose logging by setting the system property:

```bash
java -Didea.log.debug=true ... -jar formatter.jar file.java
```

## Contributing

Contributions are welcome — see [CONTRIBUTING.md](CONTRIBUTING.md). Please
report security issues per [SECURITY.md](SECURITY.md) rather than as a public
issue.

See [CHANGELOG.md](CHANGELOG.md) for release history.

## License

[MIT](LICENSE)

## Acknowledgments

Built on top of [IntelliJ IDEA Community Edition](https://www.jetbrains.com/idea/) by JetBrains.
