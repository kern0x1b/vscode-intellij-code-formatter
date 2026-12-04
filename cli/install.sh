#!/usr/bin/env bash
# Installs idea-format (the IntelliJ IDEA formatter on the command line) from a GitHub release.
#
#   curl -fsSL https://raw.githubusercontent.com/kern0x1b/vscode-intellij-code-formatter/main/cli/install.sh | bash
#
# Result: <prefix>/bin/idea-format and <prefix>/libexec/idea-format.jar (default prefix: ~/.local).
# Java 25 or newer is needed to run it; this script does not install Java.
#
# Environment (all optional):
#   IDEA_FORMAT_PREFIX    install prefix (default: $HOME/.local)
#   IDEA_FORMAT_VERSION   release to install, e.g. 2026.3.1 (default: the latest release)
#   IDEA_FORMAT_ARCHIVE   an already downloaded idea-format-<version>.tar.gz; skips the download and the
#                         checksum (used by the tests)

set -euo pipefail

REPOSITORY="kern0x1b/vscode-intellij-code-formatter"
PREFIX="${IDEA_FORMAT_PREFIX:-$HOME/.local}"

die() {
    echo "install.sh: $*" >&2
    exit 1
}

for tool in tar curl; do
    command -v "$tool" >/dev/null 2>&1 || [[ "$tool" == curl && -n "${IDEA_FORMAT_ARCHIVE:-}" ]] || die "$tool not found"
done

workdir="$(mktemp -d)"
trap 'rm -rf "$workdir"' EXIT

if [[ -n "${IDEA_FORMAT_ARCHIVE:-}" ]]; then
    [[ -f "$IDEA_FORMAT_ARCHIVE" ]] || die "no such archive: $IDEA_FORMAT_ARCHIVE"
    archive="$IDEA_FORMAT_ARCHIVE"
else
    version="${IDEA_FORMAT_VERSION:-}"
    if [[ -z "$version" ]]; then
        latest=$(curl -fsSL "https://api.github.com/repos/$REPOSITORY/releases/latest") || die "cannot find the latest release of $REPOSITORY"
        tag=$(sed -n 's/.*"tag_name": *"\([^"]*\)".*/\1/p' <<<"$latest" | head -n1)
        [[ -n "$tag" ]] || die "cannot find the latest release of $REPOSITORY"
        version="${tag#v}"
    fi
    [[ "$version" =~ ^[0-9]+(\.[0-9]+)*$ ]] || die "not a version: $version"
    name="idea-format-$version.tar.gz"
    base="https://github.com/$REPOSITORY/releases/download/v$version"
    archive="$workdir/$name"
    echo "Downloading $name"
    curl -fsSL -o "$archive" "$base/$name" || die "cannot download $base/$name"
    curl -fsSL -o "$archive.sha256" "$base/$name.sha256" || die "cannot download the checksum $base/$name.sha256"
    expected=$(cut -d' ' -f1 <"$archive.sha256")
    if command -v sha256sum >/dev/null 2>&1; then
        actual=$(sha256sum "$archive" | cut -d' ' -f1)
    else
        actual=$(shasum -a 256 "$archive" | cut -d' ' -f1)
    fi
    [[ "$expected" == "$actual" ]] || die "checksum mismatch for $name (expected $expected, got $actual)"
fi

tar -xzf "$archive" -C "$workdir" || die "cannot unpack $archive"
unpacked=$(find "$workdir" -mindepth 1 -maxdepth 1 -type d -name 'idea-format-*' | head -n1)
[[ -f "$unpacked/bin/idea-format" && -f "$unpacked/libexec/idea-format.jar" ]] || die "unexpected archive layout"

mkdir -p "$PREFIX/bin" "$PREFIX/libexec"
install -m 0755 "$unpacked/bin/idea-format" "$PREFIX/bin/idea-format"
install -m 0644 "$unpacked/libexec/idea-format.jar" "$PREFIX/libexec/idea-format.jar"
echo "Installed $PREFIX/bin/idea-format"

case ":$PATH:" in
    *":$PREFIX/bin:"*) ;;
    *) echo "Add $PREFIX/bin to your PATH." ;;
esac
command -v java >/dev/null 2>&1 || echo "Java 25 or newer is required to run idea-format (set IDEA_FORMAT_JAVA_HOME if it is not on PATH)."
