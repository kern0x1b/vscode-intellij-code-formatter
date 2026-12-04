# Packaging

## Homebrew tap

A tap is a separate GitHub repository named `homebrew-<name>` that holds `Formula/idea-format.rb`;
this directory keeps the formula to copy from, [homebrew/idea-format.rb](homebrew/idea-format.rb).
`kern0x1b/homebrew-penstock` is the model: a repository with `Formula/<name>.rb` and a short README.

```bash
brew tap kern0x1b/<name>
brew install idea-format
```

Per release:

1. The release workflow attaches `idea-format-<version>.tar.gz` and `idea-format-<version>.tar.gz.sha256` to the
   GitHub release `v<version>`.
2. In the tap, change `url` (version in the path and file name) and `sha256` (from the `.sha256` file) of the formula.
3. `brew audit --strict --online idea-format && brew test idea-format`.

The formula depends on `openjdk@25` and starts the command through an env script that sets `IDEA_FORMAT_JAVA_HOME`
and `IDEA_FORMAT_JAR`, so Homebrew's JDK is used whatever `java` is on the PATH.

## install.sh

[../install.sh](../install.sh) downloads the same archive from the GitHub release, checks its SHA-256 and copies
`bin/idea-format` and `libexec/idea-format.jar` to `$IDEA_FORMAT_PREFIX` (default `~/.local`).
