#!/usr/bin/env bash
# The Apache License 2.0 text and the NOTICE must be inside every shipped artifact: the jar, the release archive
# and the .vsix (the jar carries unmodified IntelliJ platform classes). Build them first: ./gradlew build
set -eu
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
version="$(sed -n 's/^version=//p' "$ROOT/gradle.properties")"
jar="$ROOT/cli/build/libs/idea-format.jar"
archive="$ROOT/cli/build/distributions/idea-format-$version.tar.gz"
vsix="$ROOT/vscode-extension/intellij-formatter-$version.vsix"
for artifact in "$jar" "$archive" "$vsix"; do
    [[ -f "$artifact" ]] || { echo "FAIL - $artifact is missing; build first: ./gradlew build" >&2; exit 1; }
done

failures=0
# check <artifact label> <entry listing> <entry name> <repo file>: the entry is listed and byte-identical to the repo file
check() {
    local label="$1" reader="$2" entry="$3" source="$4"
    if cmp -s <($reader "$entry") "$ROOT/$source"; then
        echo "ok   - $label contains $entry"
    else
        echo "FAIL - $label does not contain $entry identical to $source" >&2
        failures=$((failures + 1))
    fi
}
from_jar() { unzip -p "$jar" "$1"; }
from_archive() { tar -xzOf "$archive" "idea-format-$version/$1"; }
from_vsix() { unzip -p "$vsix" "$1"; }

for name in LICENSE LICENSE-APACHE-2.0 NOTICE; do
    check "the jar" from_jar "META-INF/$name" "$name"
    check "the release archive" from_archive "$name" "$name"
done
check "the .vsix" from_vsix "extension/LICENSE.txt" LICENSE
check "the .vsix" from_vsix "extension/LICENSE-APACHE-2.0" LICENSE-APACHE-2.0
check "the .vsix" from_vsix "extension/NOTICE" NOTICE

# the Apache text is the real one, not a stub
grep -q "Apache License" "$ROOT/LICENSE-APACHE-2.0" && grep -q "Version 2.0, January 2004" "$ROOT/LICENSE-APACHE-2.0" \
    && [[ "$(wc -l < "$ROOT/LICENSE-APACHE-2.0")" -gt 190 ]] \
    || { echo "FAIL - LICENSE-APACHE-2.0 is not the Apache License 2.0 text" >&2; failures=$((failures + 1)); }
# NOTICE must not promise upstream notice files inside the jar
if grep -q "upstream NOTICE files stay inside the jar" "$ROOT/NOTICE"; then
    echo "FAIL - NOTICE promises upstream NOTICE files in the jar" >&2; failures=$((failures + 1))
fi
[[ $failures -eq 0 ]] || exit 1
