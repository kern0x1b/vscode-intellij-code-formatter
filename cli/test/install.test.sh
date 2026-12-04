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

if [[ -z "${IDEA_FORMAT_JAVA_HOME:-}" ]] && [[ "$(java -version 2>&1 | grep -m1 ' version "' | cut -d'"' -f2 | cut -d. -f1)" -lt 25 ]]; then
    for candidate in "$HOME"/.gradle/jdks/*25*/*/Contents/Home "$HOME"/.gradle/jdks/*25*/*; do
        [[ -x "$candidate/bin/java" ]] && { export IDEA_FORMAT_JAVA_HOME="$candidate"; break; }
    done
fi
version=$("$work/prefix/bin/idea-format" --version)
[[ "$version" == idea-format\ * ]] || { echo "FAIL - installed command does not run: $version" >&2; exit 1; }
echo "ok   - the installed command runs ($version)"

# JDK_JAVA_OPTIONS makes `java -version` print a "Picked up" line first (Homebrew's test environment sets it)
JDK_JAVA_OPTIONS="-Dtest.marker=1" "$work/prefix/bin/idea-format" --version >/dev/null \
    || { echo "FAIL - the command breaks when JDK_JAVA_OPTIONS is set" >&2; exit 1; }
echo "ok   - the command runs with JDK_JAVA_OPTIONS set"

# The shipped jar holds only the platform classes the profile run loaded: constructs the profile misses must not
# end in NoClassDefFoundError. Each language gets a file with less common syntax.
smoke="$work/smoke"
mkdir -p "$smoke"
printf 'root = true\n\n[*]\nindent_style = space\nindent_size = 2\n' > "$smoke/.editorconfig"
printf 'text: |\n    literal\n    block\nfolded: >-\n    folded\n    text\nlist: [a,   b]\nanchor: &x {k: v}\nref: *x\n' > "$smoke/multi.yaml"
printf '{"a":[1,2,{"b":null}],  "c":"d"}\n' > "$smoke/data.json"
printf 'a = 1\\\n   continued\n# comment\nb:2\n' > "$smoke/app.properties"
printf '<?xml version="1.0"?>\n<!DOCTYPE a>\n<a><![CDATA[x]]><!-- c --><b   k="v"/></a>\n' > "$smoke/doc.xml"
printf '<!DOCTYPE html><html><body><p>a<br>b</p><script>var a=1;</script></body></html>\n' > "$smoke/page.html"
for smoke_file in multi.yaml data.json app.properties doc.xml page.html; do
    "$work/prefix/bin/idea-format" "$smoke/$smoke_file" >/dev/null 2>"$smoke/err.txt" \
        || { echo "FAIL - the shipped jar cannot format $smoke_file: $(head -n3 "$smoke/err.txt")" >&2; exit 1; }
done
echo "ok   - the shipped jar formats YAML, JSON, properties, XML and HTML with less common syntax"

if IDEA_FORMAT_ARCHIVE="$work/missing.tar.gz" IDEA_FORMAT_PREFIX="$work/p2" "$ROOT/cli/install.sh" 2>/dev/null; then
    echo "FAIL - a missing archive must fail" >&2; exit 1
fi
echo "ok   - a missing archive fails"
