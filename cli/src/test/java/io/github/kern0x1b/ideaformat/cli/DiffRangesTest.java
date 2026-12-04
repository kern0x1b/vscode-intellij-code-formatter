package io.github.kern0x1b.ideaformat.cli;

import io.github.kern0x1b.ideaformat.core.StandaloneFormatter.LineRange;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("Line diffs")
class DiffRangesTest {

    @Test
    @DisplayName("git diff -U0 gives new-side ranges per file; deletions and deleted files are skipped")
    void parsesZeroContextDiff() throws IOException {
        var diff = """
                diff --git a/src/A.java b/src/A.java
                --- a/src/A.java
                +++ b/src/A.java
                @@ -3,0 +4,2 @@ class A {
                +x
                +y
                @@ -10 +12 @@
                -old
                +new
                @@ -20,2 +21,0 @@
                -gone
                -gone
                diff --git a/src/B.java b/src/B.java
                --- a/src/B.java
                +++ /dev/null
                @@ -1,3 +0,0 @@
                -a
                -b
                -c
                """;

        var ranges = UnifiedDiffRanges.parse(new BufferedReader(new StringReader(diff)));

        assertEquals(List.of("src/A.java"), List.copyOf(ranges.keySet()));
        assertEquals(List.of(new LineRange(4, 5), new LineRange(12, 12)), ranges.get("src/A.java"));
    }

    @Test
    @DisplayName("equal texts have no hunks")
    void equalTextsHaveNoHunks() {
        assertEquals(List.of(), LineDiff.hunks("a\nb\n", "a\nb\n"));
    }

    @Test
    @DisplayName("a changed line is one hunk at its line number")
    void changedLineIsOneHunk() {
        var hunks = LineDiff.hunks("a\nb\nc\n", "a\nB\nc\n");

        assertEquals(List.of(new LineDiff.Hunk(2, 1, 1)), hunks);
    }

    @Test
    @DisplayName("an inserted line is a hunk with no original lines")
    void insertedLine() {
        var hunks = LineDiff.hunks("a\nc\n", "a\nb\nc\n");

        assertEquals(List.of(new LineDiff.Hunk(2, 0, 1)), hunks);
    }

    @Test
    @DisplayName("git's quoted paths with escapes are resolved")
    void resolvesQuotedPaths() throws IOException {
        var diff = "--- /dev/null\n+++ \"b/\\303\\244 x.java\"\n@@ -0,0 +1,2 @@\n+a\n+b\n";

        var parsed = UnifiedDiffRanges.parse(new BufferedReader(new StringReader(diff)));

        assertEquals(java.util.List.of("\u00e4 x.java"), java.util.List.copyOf(parsed.keySet()));
    }

    @Test
    @DisplayName("an added line that looks like a file header does not start a new file")
    void addedLineLookingLikeHeaderIsContent() throws IOException {
        var diff = "--- a/A.java\n+++ b/A.java\n@@ -1,0 +2,2 @@\n+++ x\n+y\n@@ -9,0 +12 @@\n+z\n";

        var parsed = UnifiedDiffRanges.parse(new BufferedReader(new StringReader(diff)));

        assertEquals(List.of("A.java"), List.copyOf(parsed.keySet()));
        assertEquals(List.of(new LineRange(2, 3), new LineRange(12, 12)), parsed.get("A.java"));
    }

    @Test
    @DisplayName("git's mnemonic prefixes (w/, i/, c/) are removed like b/")
    void removesMnemonicPrefixes() throws IOException {
        var diff = "--- i/A.java\n+++ w/src/A.java\n@@ -1 +1 @@\n-a\n+b\n";

        var parsed = UnifiedDiffRanges.parse(new BufferedReader(new StringReader(diff)));

        assertEquals(List.of("src/A.java"), List.copyOf(parsed.keySet()));
    }
}
