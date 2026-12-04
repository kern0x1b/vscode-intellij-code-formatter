#!/usr/bin/env bash
# Tests of hooks/format-on-edit.sh and git/pre-commit against the real formatter (cli/build/libs/idea-format.jar).
# Usage: agents/test/format-on-edit.test.sh   (build the jar first: ./gradlew :cli:fatJar)
set -u

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
HOOK="$ROOT/agents/hooks/format-on-edit.sh"
PRE_COMMIT="$ROOT/agents/git/pre-commit"
export IDEA_FORMAT_BIN="$ROOT/cli/scripts/idea-format"
[[ -f "$ROOT/cli/build/libs/idea-format.jar" ]] || { echo "build the jar first: ./gradlew :cli:fatJar" >&2; exit 1; }

# The pre-commit test calls idea-format directly, so a JDK 25 must be reachable: CI has it on PATH,
# a developer machine may only have the one Gradle downloaded.

WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
failures=0
passed=0

ok() { passed=$((passed + 1)); echo "ok   - $1"; }
bad() { failures=$((failures + 1)); echo "FAIL - $1" >&2; }
expect() { # expect <description> <condition exit status 0|1...> ; usage: expect "desc" command...
    local description="$1"; shift
    if "$@"; then ok "$description"; else bad "$description"; fi
}
# file_is <file> <expected content>: the whole file, byte for byte (not a substring)
file_is() { cmp -s <(printf '%s' "$2") "$1"; }

new_repo() {
    local repo="$WORK/$1"
    mkdir -p "$repo"
    git -C "$repo" init -q
    git -C "$repo" config user.email test@example.invalid
    git -C "$repo" config user.name test
    git -C "$repo" config commit.gpgsign false
    printf 'root = true\n\n[*]\nindent_style = space\nindent_size = 4\n' >"$repo/.editorconfig"
    echo "$repo"
}

UNFORMATTED_BODY='class A {
    int a;
}
'

# 1. Claude Code, tracked file: only the changed lines are formatted
repo=$(new_repo claude)
printf '%s' "$UNFORMATTED_BODY" >"$repo/A.java"
printf 'class B{int x;}\n' >"$repo/B.java"
git -C "$repo" add -A && git -C "$repo" commit -qm init
printf 'class A {\n    int a;\n    int  b ;\n}\n' >"$repo/A.java"
echo "{\"cwd\":\"$repo\",\"tool_name\":\"Edit\",\"tool_input\":{\"file_path\":\"$repo/A.java\"}}" | "$HOOK"
status=$?
expect "claude: exit 0" test "$status" -eq 0
expect "claude: only the changed line is formatted" file_is "$repo/A.java" $'class A {\n    int a;\n    int b;\n}\n'
expect "claude: untouched file is byte for byte unchanged" file_is "$repo/B.java" $'class B{int x;}\n'

# 2. a line the agent did not touch stays unformatted
repo=$(new_repo untouched)
printf 'class A {\n    int  a ;\n    int c;\n}\n' >"$repo/A.java"
git -C "$repo" add -A && git -C "$repo" commit -qm init
printf 'class A {\n    int  a ;\n    int  c2 ;\n}\n' >"$repo/A.java"
echo "{\"cwd\":\"$repo\",\"tool_input\":{\"file_path\":\"$repo/A.java\"}}" | "$HOOK"
expect "range: touched line formatted, untouched line left alone" file_is "$repo/A.java" $'class A {\n    int  a ;\n    int c2;\n}\n'

# 3. new untracked file: formatted completely
repo=$(new_repo untracked)
printf 'class N{int  a ;}\n' >"$repo/N.java"
echo "{\"cwd\":\"$repo\",\"tool_name\":\"Write\",\"tool_input\":{\"file_path\":\"$repo/N.java\"}}" | "$HOOK"
expect "untracked: whole file formatted" file_is "$repo/N.java" $'class N {\n    int a;\n}\n'

# 4. no change against HEAD: nothing happens
repo=$(new_repo nochange)
printf 'class  Z{}\n' >"$repo/Z.java"
git -C "$repo" add -A && git -C "$repo" commit -qm init
echo "{\"cwd\":\"$repo\",\"tool_input\":{\"file_path\":\"$repo/Z.java\"}}" | "$HOOK"
expect "no diff: file untouched" file_is "$repo/Z.java" $'class  Z{}\n'

# 5. other extensions are ignored
repo=$(new_repo other)
printf 'a  =  1\n' >"$repo/x.txt"
echo "{\"cwd\":\"$repo\",\"tool_input\":{\"file_path\":\"$repo/x.txt\"}}" | "$HOOK"
expect "non-java file ignored" test "$?" -eq 0

# 6. Codex apply_patch: files come from the patch text, relative to cwd
repo=$(new_repo codex)
printf 'class C{int  a ;}\n' >"$repo/C.java"
patch=$'*** Begin Patch\n*** Add File: C.java\n+class C{int  a ;}\n*** Delete File: gone.java\n*** End Patch'
jq -n --arg cwd "$repo" --arg patch "$patch" '{cwd:$cwd,tool_name:"apply_patch",tool_input:{command:$patch}}' | "$HOOK"
status=$?
expect "codex: exit 0 (deleted file skipped)" test "$status" -eq 0
expect "codex: patched file formatted" file_is "$repo/C.java" $'class C {\n    int a;\n}\n'

# 7. failures are loud: exit 2 and a message, never a silent skip
repo=$(new_repo failures)
err=$(echo "{\"cwd\":\"$repo\",\"tool_input\":{\"file_path\":\"$repo/Missing.java\"}}" | "$HOOK" 2>&1 >/dev/null); status=$?
expect "missing edited file: exit 2" test "$status" -eq 2
expect "missing edited file: message" grep -q "not found" <<<"$err"
printf 'class Q{}\n' >"$repo/Q.java"
err=$(echo "{\"cwd\":\"$repo\",\"tool_input\":{\"file_path\":\"$repo/Q.java\"}}" | IDEA_FORMAT_BIN=/nonexistent "$HOOK" 2>&1 >/dev/null); status=$?
expect "bad IDEA_FORMAT_BIN: exit 2" test "$status" -eq 2
# The hook also looks in the system JDK folders; the case needs a machine without a JDK 25 there.
system_jdk25=""
for candidate in /Library/Java/JavaVirtualMachines/*/Contents/Home /usr/lib/jvm/*; do
    [[ -x "$candidate/bin/java" ]] || continue
    major=$("$candidate/bin/java" -version 2>&1 | grep -m1 ' version "' | cut -d'"' -f2 | cut -d. -f1)
    [[ "$major" =~ ^[0-9]+$ && "$major" -ge 25 ]] && { system_jdk25="$candidate"; break; }
done
if [[ -n "$system_jdk25" ]]; then
    echo "skip - no JDK 25: this machine has one in a system folder ($system_jdk25)"
else
    err=$(echo "{\"cwd\":\"$repo\",\"tool_input\":{\"file_path\":\"$repo/Q.java\"}}" | IDEA_FORMAT_JAVA_HOME=/nonexistent JAVA_HOME=/nonexistent PATH=/usr/bin:/bin HOME=/nonexistent "$HOOK" 2>&1 >/dev/null); status=$?
    expect "no JDK 25: exit 2 with a hint" test "$status" -eq 2
    expect "no JDK 25: message names IDEA_FORMAT_JAVA_HOME" grep -q "IDEA_FORMAT_JAVA_HOME" <<<"$err"
fi
echo 'not json' | "$HOOK" 2>/dev/null
expect "garbage on stdin: exit 2" test "$?" -eq 2

# 8. git pre-commit: checks only the staged changed lines
repo=$(new_repo precommit)
printf 'class A {\n    int  old ;\n}\n' >"$repo/A.java"
git -C "$repo" add -A && git -C "$repo" commit -qm init
(cd "$repo" && "$PRE_COMMIT") ; expect "pre-commit: nothing staged passes" test "$?" -eq 0
printf 'class A {\n    int  old ;\n    int  fresh ;\n}\n' >"$repo/A.java"
git -C "$repo" add A.java
out=$(cd "$repo" && "$PRE_COMMIT" 2>&1); status=$?
expect "pre-commit: badly formatted staged line fails" test "$status" -eq 1
expect "pre-commit: reports exactly the new line, not the old unformatted one" test "$out" = "A.java:3: formatting differs

pre-commit: the lines above are not formatted. Format the changed lines with:
    git diff -U0 --cached | idea-format --diff"
printf 'class A {\n    int  old ;\n    int fresh;\n}\n' >"$repo/A.java"
git -C "$repo" add A.java
(cd "$repo" && "$PRE_COMMIT") ; expect "pre-commit: formatted staged line passes" test "$?" -eq 0

# 9. an edit that only deletes a line leaves the other unformatted lines alone
repo=$(new_repo deletion)
printf 'class A {\n    int  a ;\n    int  b ;\n}\n' >"$repo/A.java"
git -C "$repo" add -A && git -C "$repo" commit -qm init
printf 'class A {\n    int  a ;\n}\n' >"$repo/A.java"
echo "{\"cwd\":\"$repo\",\"tool_input\":{\"file_path\":\"$repo/A.java\"}}" | "$HOOK"
expect "deleted line: exit 0" test "$?" -eq 0
expect "deleted line: other lines untouched" file_is "$repo/A.java" $'class A {\n    int  a ;\n}\n'

# 10. a repository without any commit: the file counts as new and is formatted completely
repo=$(new_repo nohead)
printf 'class N{int  a ;}\n' >"$repo/N.java"
git -C "$repo" add N.java
echo "{\"cwd\":\"$repo\",\"tool_input\":{\"file_path\":\"$repo/N.java\"}}" | "$HOOK"
expect "no HEAD: exit 0" test "$?" -eq 0
expect "no HEAD: file formatted" file_is "$repo/N.java" $'class N {\n    int a;\n}\n'

# 11. pre-commit fails with 2 (not 1) when the formatter cannot run
repo=$(new_repo precommit-broken)
printf 'class A {\n}\n' >"$repo/A.java"
git -C "$repo" add A.java
(cd "$repo" && IDEA_FORMAT_BIN=/nonexistent "$PRE_COMMIT") 2>/dev/null
expect "pre-commit: unusable formatter exits 2" test "$?" -eq 2

# 12. idea-format itself: a broken setup is exit 2, never 1 ("--check found differences")
SCRIPT="$ROOT/cli/scripts/idea-format"
IDEA_FORMAT_JAR=/nonexistent "$SCRIPT" --help >/dev/null 2>&1
expect "idea-format: missing jar exits 2" test "$?" -eq 2
IDEA_FORMAT_JAVA_HOME=/nonexistent IDEA_FORMAT_JAR="$0" "$SCRIPT" --help >/dev/null 2>&1
expect "idea-format: missing Java exits 2" test "$?" -eq 2
ln -s "$SCRIPT" "$WORK/idea-format-link"
err=$(IDEA_FORMAT_JAVA_HOME=/nonexistent "$WORK/idea-format-link" --help 2>&1)
expect "idea-format: a symlink to the script finds its jar" grep -q "Java not found" <<<"$err"

# 13. Codex "Move to": only the lines the patch changed in the moved file are formatted
repo=$(new_repo moved)
printf 'class Old {\n    int  a ;\n    int  b ;\n}\n' >"$repo/Old.java"
git -C "$repo" add -A && git -C "$repo" commit -qm init
rm "$repo/Old.java"
printf 'class Old {\n    int  a ;\n    int  b2 ;\n}\n' >"$repo/New.java"
patch=$'*** Begin Patch\n*** Update File: Old.java\n*** Move to: New.java\n@@\n-    int  b ;\n+    int  b2 ;\n*** End Patch'
jq -n --arg cwd "$repo" --arg patch "$patch" '{cwd:$cwd,tool_name:"apply_patch",tool_input:{command:$patch}}' | "$HOOK"
expect "move: exit 0" test "$?" -eq 0
expect "move: changed line formatted, untouched line left alone" file_is "$repo/New.java" $'class Old {\n    int  a ;\n    int b2;\n}\n'

# 14. Codex "Move to" out of a directory that no longer exists after the move
repo=$(new_repo moved-dir)
mkdir "$repo/sub"
printf 'class Old {\n    int  a ;\n    int  b ;\n}\n' >"$repo/sub/Old.java"
git -C "$repo" add -A && git -C "$repo" commit -qm init
rm -r "$repo/sub"
printf 'class Old {\n    int  a ;\n    int  b2 ;\n}\n' >"$repo/New.java"
patch=$'*** Begin Patch\n*** Update File: sub/Old.java\n*** Move to: New.java\n@@\n-    int  b ;\n+    int  b2 ;\n*** End Patch'
jq -n --arg cwd "$repo" --arg patch "$patch" '{cwd:$cwd,tool_name:"apply_patch",tool_input:{command:$patch}}' | "$HOOK"
expect "move from a removed directory: exit 0" test "$?" -eq 0
expect "move from a removed directory: changed line formatted, untouched line left alone" file_is "$repo/New.java" $'class Old {\n    int  a ;\n    int b2;\n}\n'

echo "$passed passed, $failures failed"
[[ $failures -eq 0 ]]
