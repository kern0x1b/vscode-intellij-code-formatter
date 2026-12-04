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

# The download branch without the network: the "release" is a directory of file:// URLs. The archive and its
# .sha256 are named as the release workflow names them (sha256sum format: "<sum>  <file name>").
sha256_of() { if command -v sha256sum >/dev/null 2>&1; then sha256sum "$1" | cut -d' ' -f1; else shasum -a 256 "$1" | cut -d' ' -f1; fi; }
release="$work/release"
mkdir -p "$release"
cp "$archive" "$release/idea-format-9.9.9.tar.gz"
printf '%s  idea-format-9.9.9.tar.gz\n' "$(sha256_of "$release/idea-format-9.9.9.tar.gz")" > "$release/idea-format-9.9.9.tar.gz.sha256"
download() { # download <prefix name>: the install from the file:// "release"; prints stderr to the file err-<name>
    IDEA_FORMAT_VERSION=9.9.9 IDEA_FORMAT_DOWNLOAD_URL="file://$release" IDEA_FORMAT_PREFIX="$work/$1" \
        "$ROOT/cli/install.sh" >/dev/null 2>"$work/err-$1"
}

download good || { echo "FAIL - a download with a matching checksum must install: $(cat "$work/err-good")" >&2; exit 1; }
[[ -x "$work/good/bin/idea-format" && -f "$work/good/libexec/idea-format.jar" ]] \
    || { echo "FAIL - the download with a matching checksum did not install the files" >&2; exit 1; }
echo "ok   - a download with a matching SHA-256 installs"

printf '%064d  idea-format-9.9.9.tar.gz\n' 0 > "$release/idea-format-9.9.9.tar.gz.sha256"
if download wrongsum; then echo "FAIL - a checksum mismatch must fail" >&2; exit 1; fi
grep -q "checksum mismatch for idea-format-9.9.9.tar.gz" "$work/err-wrongsum" \
    || { echo "FAIL - the mismatch message is missing: $(cat "$work/err-wrongsum")" >&2; exit 1; }
[[ ! -e "$work/wrongsum/bin/idea-format" ]] || { echo "FAIL - a checksum mismatch installed files" >&2; exit 1; }
echo "ok   - a SHA-256 mismatch fails with 'checksum mismatch' and installs nothing"

printf '%s  idea-format-9.9.9.tar.gz\n' "$(sha256_of "$release/idea-format-9.9.9.tar.gz")" > "$release/idea-format-9.9.9.tar.gz.sha256"
printf 'tampered' >> "$release/idea-format-9.9.9.tar.gz"
if download tampered; then echo "FAIL - an archive changed after the checksum was made must fail" >&2; exit 1; fi
grep -q "checksum mismatch" "$work/err-tampered" || { echo "FAIL - the tampered archive was not reported as a mismatch" >&2; exit 1; }
echo "ok   - an archive that no longer matches its .sha256 fails"
cp "$archive" "$release/idea-format-9.9.9.tar.gz"

: > "$release/idea-format-9.9.9.tar.gz.sha256"
if download emptysum; then echo "FAIL - an empty .sha256 must fail" >&2; exit 1; fi
grep -q "checksum mismatch" "$work/err-emptysum" || { echo "FAIL - an empty .sha256 was not reported as a mismatch" >&2; exit 1; }
echo "ok   - an empty .sha256 fails instead of passing"

rm "$release/idea-format-9.9.9.tar.gz.sha256"
if download nosum; then echo "FAIL - a missing .sha256 must fail" >&2; exit 1; fi
grep -q "cannot download the checksum" "$work/err-nosum" || { echo "FAIL - the missing .sha256 was not reported" >&2; exit 1; }
echo "ok   - a missing .sha256 fails"
