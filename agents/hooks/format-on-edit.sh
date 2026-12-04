#!/usr/bin/env bash
# format-on-edit.sh - formats the lines an AI agent just changed, with idea-format.
#
# Runs as a PostToolUse hook of Claude Code (tools Edit, Write, MultiEdit) and of Codex (tool apply_patch).
# Reads the hook JSON from stdin, takes the edited file(s) from it and formats only the lines that differ
# from git HEAD (a new or untracked file is formatted completely). The style comes from the .editorconfig
# found from the file's path (`ij_*` keys), exactly as in the IDE.
#
# Any failure is printed to stderr with exit code 2, which both agents show to the model; nothing falls back.
#
# Environment (all optional):
#   IDEA_FORMAT_BIN         path of the idea-format command (default: idea-format on PATH, then cli/scripts
#                           of this repository)
#   IDEA_FORMAT_JAVA_HOME   JDK 25+ home; without it JAVA_HOME, java on PATH and the usual JDK folders are tried
#   IDEA_FORMAT_EXTENSIONS  space separated extensions to format (default: java)

set -u

fail() {
    echo "idea-format hook: $*" >&2
    exit 2
}

command -v jq >/dev/null 2>&1 || fail "jq not found (install it: brew install jq, apt install jq)"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
EXTENSIONS="${IDEA_FORMAT_EXTENSIONS:-java}"

find_formatter() {
    if [[ -n "${IDEA_FORMAT_BIN:-}" ]]; then
        [[ -x "$IDEA_FORMAT_BIN" ]] || fail "IDEA_FORMAT_BIN is not executable: $IDEA_FORMAT_BIN"
        FORMATTER="$IDEA_FORMAT_BIN"
    elif command -v idea-format >/dev/null 2>&1; then
        FORMATTER="$(command -v idea-format)"
    elif [[ -x "$SCRIPT_DIR/../../cli/scripts/idea-format" ]]; then
        FORMATTER="$SCRIPT_DIR/../../cli/scripts/idea-format"
    else
        fail "idea-format not found: install it (see README) or set IDEA_FORMAT_BIN"
    fi
}

java_major() {
    "$1/bin/java" -version 2>&1 | grep -m1 ' version "' | cut -d'"' -f2 | sed 's/[^0-9].*//'
}

# The formatter needs Java 25+. The first JDK that is new enough wins; JAVA_HOME often points at the
# project's older JDK and is only used when it qualifies.
find_java_home() {
    local candidate major path_java
    path_java="$(command -v java 2>/dev/null || true)"
    for candidate in "${IDEA_FORMAT_JAVA_HOME:-}" "${JAVA_HOME:-}" \
        "${path_java:+$(dirname "$(dirname "$(readlink -f "$path_java" 2>/dev/null || echo "$path_java")")")}" \
        /Library/Java/JavaVirtualMachines/*/Contents/Home \
        "$HOME"/Library/Java/JavaVirtualMachines/*/Contents/Home \
        "$HOME"/.gradle/jdks/*/*/Contents/Home "$HOME"/.gradle/jdks/*/* \
        "$HOME"/.sdkman/candidates/java/* \
        /usr/lib/jvm/*; do
        [[ -n "$candidate" && -x "$candidate/bin/java" ]] || continue
        major=$(java_major "$candidate")
        if [[ "$major" =~ ^[0-9]+$ && "$major" -ge 25 ]]; then
            echo "$candidate"
            return 0
        fi
    done
    return 1
}

has_extension() {
    local extension
    for extension in $EXTENSIONS; do
        [[ "$1" == *".$extension" ]] && return 0
    done
    return 1
}

payload=$(cat)
cwd=$(jq -r '.cwd // empty' <<<"$payload") || fail "cannot parse hook JSON from stdin"
[[ -n "$cwd" ]] || cwd="$PWD"

# Claude Code: tool_input.file_path. Codex apply_patch: the patch text in tool_input.command; the files
# are on its "*** Add File:", "*** Update File:" and "*** Move to:" lines.
files=()
file_path=$(jq -r '.tool_input.file_path // empty' <<<"$payload")
if [[ -n "$file_path" ]]; then
    files+=("$file_path")
else
    patch=$(jq -r '.tool_input.command // empty' <<<"$payload")
    while IFS= read -r patched_file; do
        [[ -n "$patched_file" ]] && files+=("$patched_file")
    done < <(sed -n -e 's/^\*\*\* Add File: //p' -e 's/^\*\*\* Update File: //p' -e 's/^\*\*\* Move to: //p' <<<"$patch")
fi
[[ ${#files[@]} -gt 0 ]] || exit 0

selected=()
for file in "${files[@]}"; do
    has_extension "$file" || continue
    [[ "$file" == /* ]] || file="$cwd/$file"
    # a file a patch deleted or moved away is not there any more: nothing to format
    [[ -f "$file" ]] || { [[ -n "$file_path" ]] && fail "edited file not found: $file"; continue; }
    selected+=("$file")
done
[[ ${#selected[@]} -gt 0 ]] || exit 0

find_formatter
java_home=$(find_java_home) || fail "no JDK 25+ found (install JDK 25 or set IDEA_FORMAT_JAVA_HOME)"
export IDEA_FORMAT_JAVA_HOME="$java_home"

for file in "${selected[@]}"; do
    file_dir=$(cd "$(dirname "$file")" && pwd) || fail "cannot enter the directory of $file"
    file_name=$(basename "$file")

    # Tracked in the git repository it lives in?
    # (a repository without a commit has no HEAD to compare with: its files are all new)
    if git -C "$file_dir" rev-parse --verify --quiet HEAD >/dev/null 2>&1 \
        && git -C "$file_dir" ls-files --error-unmatch -- "$file_name" >/dev/null 2>&1; then
        diff_output=$(cd "$file_dir" && git diff --no-color --no-ext-diff --no-renames --src-prefix=a/ --dst-prefix=b/ --relative -U0 HEAD -- "$file_name") || fail "git diff failed for $file"
        [[ -n "$diff_output" ]] || continue   # nothing changed against HEAD, nothing to format
        (cd "$file_dir" && "$FORMATTER" --diff <<<"$diff_output") || fail "formatter failed for $file (exit $?)"
    else
        # Not in git, or a new untracked file: the whole file is new.
        "$FORMATTER" "$file" || fail "formatter failed for $file (exit $?)"
    fi
done
