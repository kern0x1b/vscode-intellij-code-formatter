# Security Policy

## Supported versions

Only the latest release (command line jar, VS Code extension, agent hooks) receives security fixes.

## Reporting a vulnerability

Please do not open a public issue. Use
[GitHub private vulnerability reporting](https://github.com/kern0x1b/vscode-intellij-code-formatter/security/advisories/new).
Include the affected version, what happens, and steps to reproduce. Expect a first answer within a few days.

## Scope notes

- Formatting runs entirely locally; no source code is sent anywhere. The tool makes no network requests.
  Only `cli/install.sh` downloads (the release archive and its SHA-256 file from the same GitHub release), and the
  build downloads the IntelliJ platform modules from the JetBrains Maven repository. `install.sh` compares the
  archive with that SHA-256, which catches a damaged or truncated download. It does not authenticate the release:
  the archive and its checksum come from the same place, so someone who can replace the one can replace the other.
  Build from source (`./gradlew :cli:releaseArchive`) when that matters.
- The jar bundles unmodified IntelliJ platform classes (Apache License 2.0, see [NOTICE](NOTICE)); vulnerabilities in
  those classes are fixed by moving `intellijBuild` to a newer release.
- The VS Code extension starts `java -jar` on a temporary copy of the document; the path of the Java executable is the
  `intellijFormatter.javaPath` setting, which has machine scope: a workspace cannot set it. The workspace can set
  `intellijFormatter.codeStylePath` (an XML file read by the formatter); in an untrusted workspace VS Code ignores it.
- The agent hooks run `idea-format` on files the agent edited; they execute no code from those files.
