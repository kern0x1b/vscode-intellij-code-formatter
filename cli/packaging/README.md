# Packaging

## Homebrew tap

No tap is published yet. A tap is a separate GitHub repository named `homebrew-<name>` that holds `Formula/idea-format.rb`;
this directory keeps the formula to copy from, [homebrew/idea-format.rb.in](homebrew/idea-format.rb.in) (a template, see below).
`kern0x1b/homebrew-penstock` is the model: a repository with `Formula/<name>.rb` and a short README.

```bash
brew tap kern0x1b/<name>
brew install idea-format
```

The formula is kept as a template, [homebrew/idea-format.rb.in](homebrew/idea-format.rb.in), because its `url` and
`sha256` change with every release. [homebrew/render-formula.sh](homebrew/render-formula.sh) fills them in:

```bash
cli/packaging/homebrew/render-formula.sh <version> <sha256-of-the-archive> [archive-url] > idea-format.rb
```

Per release:

1. Pushing the tag `v<version>` runs the release workflow. It attaches `idea-format-<version>.tar.gz`, its `.sha256`
   and the finished `idea-format.rb` (with the real checksum) to the draft GitHub release.
   Publish the draft by hand: `install.sh` without `IDEA_FORMAT_VERSION` reads `releases/latest`, which ignores drafts.
2. Copy `idea-format.rb` to `Formula/idea-format.rb` of the tap and commit it.
3. `brew audit --strict idea-format && brew test idea-format`.

To try the formula on a local archive before a release, render it with the archive's checksum and a `file://` URL
into a throw-away tap, then install from source:

```bash
./gradlew :cli:releaseArchive
archive="$PWD/cli/build/distributions/idea-format-<version>.tar.gz"
brew tap-new --no-git local/test
cli/packaging/homebrew/render-formula.sh <version> "$(shasum -a 256 "$archive" | cut -d' ' -f1)" "file://$archive" \
  > "$(brew --repository local/test)/Formula/idea-format.rb"
brew install --build-from-source local/test/idea-format && brew test local/test/idea-format
```

The formula depends on `openjdk@25` and starts the command through an env script that sets `IDEA_FORMAT_JAVA_HOME`
and `IDEA_FORMAT_JAR`, so Homebrew's JDK is used whatever `java` is on the PATH.

## install.sh

[../install.sh](../install.sh) downloads the same archive from the GitHub release, checks its SHA-256 and copies
`bin/idea-format` and `libexec/idea-format.jar` to `$IDEA_FORMAT_PREFIX` (default `~/.local`).
