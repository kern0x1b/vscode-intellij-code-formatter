#!/usr/bin/env bash
# Tests the Homebrew formula renderer (no network, no Homebrew needed).
set -eu
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
render="$ROOT/cli/packaging/homebrew/render-formula.sh"
sha=$(printf 'ab%.0s' {1..32})

formula=$("$render" 2026.3.1 "$sha")
grep -q "releases/download/v2026.3.1/idea-format-2026.3.1.tar.gz" <<<"$formula" || { echo "FAIL - default URL" >&2; exit 1; }
grep -q "sha256 \"$sha\"" <<<"$formula" || { echo "FAIL - checksum not filled in" >&2; exit 1; }
! grep -q '@[A-Z0-9]*@' <<<"$formula" || { echo "FAIL - placeholders left" >&2; exit 1; }
echo "ok   - renders the release URL and the checksum"

"$render" 2026.3.1 "$sha" "file:///tmp/idea-format-2026.3.1.tar.gz" | grep -q 'url "file:///tmp/idea-format-2026.3.1.tar.gz"' \
    || { echo "FAIL - custom URL" >&2; exit 1; }
echo "ok   - a custom URL replaces the release URL"

if "$render" 2026.3.1 "not-a-checksum" 2>/dev/null; then echo "FAIL - a bad checksum must fail" >&2; exit 1; fi
if "$render" "v1" "$sha" 2>/dev/null; then echo "FAIL - a bad version must fail" >&2; exit 1; fi
echo "ok   - a bad checksum or version fails"

if command -v ruby >/dev/null 2>&1; then
    "$render" 2026.3.1 "$sha" | ruby -c >/dev/null || { echo "FAIL - the formula is not valid Ruby" >&2; exit 1; }
    echo "ok   - the formula is valid Ruby"
fi
