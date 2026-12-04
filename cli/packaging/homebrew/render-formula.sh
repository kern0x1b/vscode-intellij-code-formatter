#!/usr/bin/env bash
# render-formula.sh - fills idea-format.rb.in with the values of a release and prints the formula.
#
#   render-formula.sh <version> <sha256-of-the-archive> [archive-url]
#
# The URL defaults to the archive of the GitHub release v<version>; pass another one (file://...) to test a
# local archive. The release workflow runs this with the checksum of the archive it just built.

set -euo pipefail

[[ $# -ge 2 && $# -le 3 ]] || { echo "usage: render-formula.sh <version> <sha256> [archive-url]" >&2; exit 2; }
version="$1"
sha256="$2"
url="${3:-https://github.com/kern0x1b/vscode-intellij-code-formatter/releases/download/v$version/idea-format-$version.tar.gz}"

[[ "$version" =~ ^[0-9]+(\.[0-9]+)*$ ]] || { echo "render-formula.sh: not a version: $version" >&2; exit 2; }
[[ "$sha256" =~ ^[0-9a-f]{64}$ ]] || { echo "render-formula.sh: not a SHA-256 (64 lower-case hex digits): $sha256" >&2; exit 2; }
[[ "$url" =~ ^[A-Za-z0-9:/._~%+=-]+$ ]] || { echo "render-formula.sh: the URL has characters that are not allowed: $url" >&2; exit 2; }

template="$(dirname "${BASH_SOURCE[0]}")/idea-format.rb.in"
formula=$(sed -e "s|@SHA256@|$sha256|g" -e "s|@URL@|$url|g" "$template")
if grep -q '@[A-Z0-9]*@' <<<"$formula"; then
    echo "render-formula.sh: placeholders left in $template" >&2
    exit 1
fi
echo "$formula"
