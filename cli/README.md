# idea-format (command line)

The IntelliJ IDEA formatter as a command. Formats Java, XML, HTML, JSON, YAML and `.properties` with IntelliJ's own
engine, no IDE installed. Part of the [idea-format monorepo](../README.md).

## Install

Needs **Java 25 or newer** to run.

```bash
# From source: build the release archive, install it to ~/.local/bin/idea-format (IDEA_FORMAT_PREFIX changes the prefix)
./gradlew :cli:releaseArchive  # cli/build/distributions/idea-format-<version>.tar.gz
IDEA_FORMAT_ARCHIVE=cli/build/distributions/idea-format-<version>.tar.gz cli/install.sh

# Or run the script in place, without installing
./gradlew :cli:fatJar          # cli/build/libs/idea-format.jar
cli/scripts/idea-format --help

# From a release: needs a release that carries idea-format-<version>.tar.gz and its .sha256 (none is published yet:
# v2026.3.1 predates the archive). IDEA_FORMAT_VERSION picks the release, the default is the latest.
curl -fsSL https://raw.githubusercontent.com/kern0x1b/vscode-intellij-code-formatter/main/cli/install.sh | bash
```

No Homebrew tap is published yet; the formula template is in [packaging/homebrew](packaging/README.md).

If `java` on your PATH is older than 25, point the command at a JDK 25:
`export IDEA_FORMAT_JAVA_HOME=/path/to/jdk-25`. `IDEA_FORMAT_JAR` overrides the jar location.

## Use

```bash
idea-format src/A.java src/B.java            # format in place, several files in one JVM
idea-format Foo.java:10-20,30-35 Bar.java:5-9  # only these lines (1-based, inclusive)
idea-format --lines 10:20 Foo.java           # the same range for every file without its own
idea-format --check src/A.java               # write nothing; print file:line of every difference
git diff --relative -U0 | idea-format --diff              # format only the changed lines
git diff --relative -U0 | idea-format --check --diff      # report only the changed lines
idea-format --style Project.xml src/A.java   # explicit IntelliJ code style XML
```

| Option | Meaning |
|---|---|
| `--check` | Format in memory, write nothing, print `file:line: formatting differs`, exit 1 if any |
| `--diff` | Read `git diff -U0` from stdin and format the changed lines of the files in it (unsupported types are skipped) |
| `-s`, `--style <xml>` | IntelliJ code style (`Project.xml` or an exported scheme) |
| `--no-editorconfig` | Ignore `.editorconfig` files |
| `--editorconfig-for <path>` | Search `.editorconfig` from another path, for a temporary copy of a real file (one file per run) |
| `--default-style` | Allow IntelliJ's built-in defaults when no style is found |
| `--lines <start:end>` | Range for every file argument without its own |
| `--verbose` | Report what was applied, including `ij_*` keys no supported language reads |
| `--` | End of options: every following argument is a file name (for a name that starts with `-`) |
| `-h`, `-v` | Help, version (the IntelliJ build the jar was made from) |

Exit codes: `0` success, `1` `--check` found differences, `2` error (bad arguments, unreadable file or style,
unsupported file type, no style).

### Style: `.editorconfig` first

There is **no silent fallback**: a run needs a style, either `--style <xml>` or an `.editorconfig` section that
matches the file. `--default-style` opts into IntelliJ's defaults explicitly.

`.editorconfig` is looked up from each file upwards. Sections match by their glob, nested files override parent
files, `root = true` stops the search and `unset` removes a value. The standard keys (`indent_size`, `tab_width`,
`indent_style`, `max_line_length`) apply to every language; `ij_<language>_*` and `ij_any_*` keys go through
IntelliJ's own code style property mappers, so they mean what they mean in the IDE. With `--style` and an
`.editorconfig` together, the `.editorconfig` is applied on top of the XML, as in the IDE.

Supported files: `.java`; `.xml .xsd .xsl .xslt .wsdl .fxml .pom`; `.html .htm .xhtml`; `.json`; `.yaml .yml`;
`.properties`. Kotlin and Groovy are not supported (their formatters are not published as separate platform modules).

### Without the script

```bash
java --add-opens java.base/java.lang=ALL-UNNAMED --add-opens java.base/java.lang.reflect=ALL-UNNAMED \
     --add-opens java.base/java.io=ALL-UNNAMED --add-opens java.base/java.util=ALL-UNNAMED \
     --add-opens java.base/java.util.concurrent=ALL-UNNAMED --add-opens java.desktop/sun.awt=ALL-UNNAMED \
     --add-opens java.desktop/java.awt=ALL-UNNAMED --add-opens java.desktop/javax.swing=ALL-UNNAMED \
     -Djava.awt.headless=true -jar idea-format.jar --check src/A.java
```

This needs Java 25 or newer, and **the check is yours**: the jar is compiled for Java 25, so an older JVM refuses to
load it and exits with code **1** (`UnsupportedClassVersionError`), the same code as "`--check` found differences".
The `idea-format` script checks the version first and exits with 2. Without the script, run `java -version` before
you rely on the exit code (a CI job should pin Java 25, as in the example below).

Debug output of the bootstrap (every registration step, and the extension points the platform had already registered):
`JAVA_TOOL_OPTIONS=-Dformatter.debug=true idea-format ...`. Nothing the bootstrap needs is skipped silently: a step
that fails (for example after a bump of `intellijBuild`) ends the run with exit code 2 and a message naming the step
(with the stack trace under `-Dformatter.debug=true`).

## CI example

```yaml
- uses: actions/checkout@v4
  with: { fetch-depth: 0 }   # origin/main must be in the clone
- uses: actions/setup-java@v4
  with: { distribution: temurin, java-version: '25' }
# once a release carries the archive (see Install); until then build it: ./gradlew :cli:releaseArchive
- run: curl -fsSL https://raw.githubusercontent.com/kern0x1b/vscode-intellij-code-formatter/main/cli/install.sh | bash
- run: git diff --relative -U0 origin/main... | ~/.local/bin/idea-format --check --diff
```

## How it works

`FormatterBootstrap` starts a minimal headless IntelliJ platform: a mock application and the few services
formatting needs (`services/`), registered through the platform's own extension points. The source is parsed to a PSI
tree and formatted by `CodeStyleManager` inside a write action. `.editorconfig` is read by `config/` and mapped to
code style settings with the platform's mappers.

```
cli/src/main/java/io/github/kern0x1b/ideaformat/
  IdeaFormat.java          entry point (--help, --version)
  cli/                     argument parsing, --check, --diff, line ranges
  config/                  code style XML, .editorconfig lookup, ij_* mapping
  core/                    StandaloneFormatter (the API), exceptions, line-ending handling
  bootstrap/               headless platform start-up, registration of extension points
  services/                minimal implementations of the platform services formatting touches
cli/src/profile/           files formatted at build time to learn which classes the slim jar needs
cli/src/test/              unit tests, reference tests (output produced by IntelliJ), CLI tests
```

### Slim jar

`fatJar` packs only the classes a formatting run loads. `./gradlew :cli:profileClasses` formats the files in
`cli/src/profile` (a sample of each language, 55 Java files from intellij-community, line ranges, an XML style) with
`-Xlog:class+load`; the jar then contains exactly those classes plus the complete language packages (PSI,
formatting, `java`, `json`, `yaml`, `xml`), so unseen constructs still format. If a new construct fails with
`NoClassDefFoundError`, add a file using it to `cli/src/profile/corpus` and rebuild.

### IntelliJ version

One property, `intellijBuild` in the root `gradle.properties` (a build number from the
[JetBrains repository](https://www.jetbrains.com/intellij-repository/releases)). The build resolves the platform
modules from Maven; no IDE is downloaded. After changing it run `./gradlew build`; the class profile is regenerated.

### Tests

`./gradlew :cli:test` runs the unit tests and the reference test: `cli/src/test/resources/reference` holds inputs and
the output IntelliJ itself produces, with default settings and with `ij_*` keys from `.editorconfig`. Other tests
check that a missing or broken style fails instead of formatting with defaults. `install.sh` is tested against the
release archive.

### As a library

The classes are in the jar (not published to Maven):

```java
CodeStyleLoader.loadFromFile("/path/to/code-style.xml");          // a style first
String formatted = StandaloneFormatter.formatCode(source, "A.java");
String ranged = StandaloneFormatter.formatCodeRange(source, "A.java", 1, 5);  // 1-based, inclusive
```

Packages: `io.github.kern0x1b.ideaformat.core`, `...config`.

## Agreement with IntelliJ IDEA

The output was compared with IntelliJ IDEA 2026.3.1 (build 263.8311.190), run headless as `format.sh -allowDefaults`,
once, on a copy of every one of the 13,894 Java files of a large Gradle/Bazel monorepo with its own `.editorconfig`
(the monorepo and the comparison scripts are not part of this repository, so the result cannot be reproduced from it):
IntelliJ changed 1,929 files, `idea-format` changed the same 1,929 and produced byte-identical text for all.
Other languages, with the same IDE and the same `.editorconfig` files: a sample of 216 XML, JSON, YAML and
`.properties` files (every 12th tracked file) is identical, and so are 2,100 of the 2,111 JSON and YAML files of the
monorepo (IntelliJ changed 571 of them, `idea-format` the same 571). The 11 that differ are Helm templates
(`{{ ... }}` is not YAML); the only difference is whether a blank line inside such a pseudo-YAML text keeps an
indent. The cause is not known.

## Packaging

`./gradlew :cli:releaseArchive` builds `idea-format-<version>.tar.gz` (`bin/idea-format`, `libexec/idea-format.jar`,
`LICENSE`, `NOTICE`), which `install.sh` and the Homebrew formula unpack. [packaging/README.md](packaging/README.md)
describes the Homebrew tap.
