# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [2026.3.1] - 2026-12-04

### Changed
- Engine is IntelliJ IDEA 2026.3.1 (build 263.8311.190), set by the single `intellijBuild` property and resolved
  from the JetBrains Maven repository instead of a downloaded IDE distribution.
- The jar holds only the classes a formatting run loads (about 15 MB instead of 165 MB).
- Java 25 is required.
- Without a style the CLI fails instead of formatting with defaults; `--default-style` opts in explicitly.

### Added
- Several files per run, per-file line ranges (`File.java:10-20,30-35`), `--check` (prints `file:line`, exit 1),
  `--diff` (changed lines from `git diff -U0`).
- `--editorconfig-for <path>`: look up `.editorconfig` from another path (the VS Code extension formats a temporary copy).
- `.editorconfig` support with `ij_*` keys, looked up from each file upwards.
- Reference tests against output produced by IntelliJ; tests for broken or missing styles.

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
