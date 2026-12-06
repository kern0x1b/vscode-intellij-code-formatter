# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [2026.3.4] - 2026-12-06

The engine stays IntelliJ IDEA 2026.3.1.

### Changed
- The engine formats Kotlin files now; the extension still does not offer them (it will, in a later version).

## [2026.3.3] - 2026-12-05

The engine stays IntelliJ IDEA 2026.3.1.

### Changed
- New extension icon
- The repository is renamed to `intellij-code-formatter`

## [2026.3.2] - 2026-12-04

The engine stays IntelliJ IDEA 2026.3.1.

### Fixed
- `intellijFormatter.codeStylePath` pointing to a file that does not exist is an error now; it used to switch to the
  default style silently.
- A missing Java, or a Java older than 25, is reported with the setting to change (`intellijFormatter.javaPath`).
- Kotlin, Groovy and Gradle files are no longer offered to the formatter (it rejects them, which showed an error
  on every format and took the default-formatter slot from other extensions). Their language settings and the
  unused `intellijFormatter.formatOnSave` setting are removed.
- A JVM that is killed is reported as a failure instead of a silent success.
- Each run uses a private temporary directory.
- `java.util.concurrent` is opened for the JVM, as in the command line tool.

### Changed
- The package carries `LICENSE-APACHE-2.0` and `NOTICE` (the bundled jar holds unmodified Apache-2.0 IntelliJ platform classes).
- README rewritten; Marketplace description, keywords and links updated.

## [2026.3.1] - 2026-12-04

### Changed
- Engine is IntelliJ IDEA 2026.3.1; the bundled jar is the slim one (about 15 MB instead of 165 MB).
- Java 25 is required.

### Added
- `.editorconfig` files next to the real file are applied (`ij_*` keys included).

### Fixed
- The editor formats a temporary copy, which hid `.editorconfig` files next to the real file.

### Removed
- Kotlin and Groovy formatting (no separately published platform modules).

## [2025.3.2] - 2026-02-05

### Fixed
- Fixed critical bug where files with CRLF (Windows) line endings would not format correctly
- Fixed range formatting not working with CRLF line endings
- Improved line ending detection and preservation
  - Formatter now detects original line endings (CRLF, LF, CR)
  - Normalizes to LF internally for IntelliJ Platform compatibility
  - Converts back to original line endings after formatting
- Fixed `getLineStartOffset()` and `getLineEndOffset()` methods to handle all line ending types

### Technical Details
- Added `detectLineEnding()` method to identify line ending style
- Added `normalizeLineEndings()` to convert all line endings to LF
- Added `convertLineEndings()` to restore original line endings after formatting
- Updated offset calculation methods to correctly handle CRLF sequences

## [2025.3.1] - 2025-12-25

### Added
- Initial release with IntelliJ 2025.3.1 formatting engine support.
