#!/usr/bin/env bash
# Tests install.sh with the archive built by :cli:releaseArchive (no network).
set -eu
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
archive=$(find "$ROOT/cli/build/distributions" -name "idea-format-*.tar.gz" | head -n1)
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

IDEA_FORMAT_ARCHIVE="$archive" IDEA_FORMAT_PREFIX="$work/prefix" "$ROOT/cli/install.sh" >/dev/null
[[ -x "$work/prefix/bin/idea-format" ]] || { echo "FAIL - bin/idea-format missing" >&2; exit 1; }
[[ -f "$work/prefix/libexec/idea-format.jar" ]] || { echo "FAIL - libexec jar missing" >&2; exit 1; }
echo "ok   - installs bin/idea-format and libexec/idea-format.jar"

if [[ -z "${IDEA_FORMAT_JAVA_HOME:-}" ]] && [[ "$(java -version 2>&1 | head -n1 | cut -d'"' -f2 | cut -d. -f1)" -lt 25 ]]; then
    for candidate in "$HOME"/.gradle/jdks/*25*/*/Contents/Home "$HOME"/.gradle/jdks/*25*/*; do
        [[ -x "$candidate/bin/java" ]] && { export IDEA_FORMAT_JAVA_HOME="$candidate"; break; }
    done
fi
version=$("$work/prefix/bin/idea-format" --version)
[[ "$version" == idea-format\ * ]] || { echo "FAIL - installed command does not run: $version" >&2; exit 1; }
echo "ok   - the installed command runs ($version)"

if IDEA_FORMAT_ARCHIVE="$work/missing.tar.gz" IDEA_FORMAT_PREFIX="$work/p2" "$ROOT/cli/install.sh" 2>/dev/null; then
    echo "FAIL - a missing archive must fail" >&2; exit 1
fi
echo "ok   - a missing archive fails"
