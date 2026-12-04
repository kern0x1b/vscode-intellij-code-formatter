package io.github.kern0x1b.ideaformat.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName(".editorconfig section glob syntax")
class GlobTest {

    private static boolean matches(String glob, String path) {
        return Glob.compile(glob).matches(path);
    }

    @Test
    @DisplayName("a character class matches its members and ranges; [!...] matches everything else")
    void characterClasses() {
        assertTrue(matches("file[abc].txt", "fileb.txt"));
        assertFalse(matches("file[abc].txt", "filed.txt"));
        assertTrue(matches("file[a-c].txt", "filec.txt"));
        assertFalse(matches("file[a-c].txt", "filed.txt"));
        assertTrue(matches("file[!abc].txt", "filed.txt"));
        assertFalse(matches("file[!abc].txt", "filea.txt"));
        assertFalse(matches("file[!a-c].txt", "fileb.txt"));
    }

    @Test
    @DisplayName("a dash first or last in a character class is literal")
    void dashInCharacterClass() {
        assertTrue(matches("file[a-].txt", "file-.txt"));
        assertTrue(matches("file[a-].txt", "filea.txt"));
        assertFalse(matches("file[a-].txt", "fileb.txt"));
        assertTrue(matches("file[-a].txt", "file-.txt"));
    }

    @Test
    @DisplayName("an empty, reversed or unfinished negated character class is an error")
    void invalidCharacterClasses() {
        assertThrows(IllegalArgumentException.class, () -> Glob.compile("file[].txt"));
        assertThrows(IllegalArgumentException.class, () -> Glob.compile("file[!].txt"));
        assertThrows(IllegalArgumentException.class, () -> Glob.compile("file[c-a].txt"));
    }

    @Test
    @DisplayName("an unmatched [ is literal text")
    void unmatchedBracketIsLiteral() {
        assertTrue(matches("file[.txt", "file[.txt"));
        assertFalse(matches("file[.txt", "filea.txt"));
    }

    @Test
    @DisplayName("? matches one character but never a slash")
    void questionMark() {
        assertTrue(matches("src/a?c.txt", "src/abc.txt"));
        assertFalse(matches("src/a?c.txt", "src/ac.txt"));
        assertFalse(matches("src/a?c.txt", "src/a/c.txt"));
    }

    @Test
    @DisplayName("a choice {a,b} matches either alternative, nested choices and escaped commas included")
    void choices() {
        assertTrue(matches("*.{java,kt}", "Main.java"));
        assertTrue(matches("*.{java,kt}", "src/Main.kt"));
        assertFalse(matches("*.{java,kt}", "Main.txt"));
        assertTrue(matches("x.{a,{b,c}}", "x.b"));
        assertTrue(matches("x.{a,{b,c}}", "x.c"));
        assertFalse(matches("x.{a,{b,c}}", "x.d"));
        assertTrue(matches("x.{a\\,b,c}", "x.a,b"));
        assertFalse(matches("x.{a\\,b,c}", "x.a"));
    }

    @Test
    @DisplayName("an unmatched { is literal text")
    void unmatchedBraceIsLiteral() {
        assertTrue(matches("file{.txt", "file{.txt"));
        assertTrue(matches("file{a.txt", "file{a.txt"));
    }

    @Test
    @DisplayName("a numeric range {n1..n2} matches the integers from one bound to the other, in either order")
    void numericRanges() {
        assertTrue(matches("file{1..3}.txt", "file1.txt"));
        assertTrue(matches("file{1..3}.txt", "file3.txt"));
        assertFalse(matches("file{1..3}.txt", "file0.txt"));
        assertFalse(matches("file{1..3}.txt", "file4.txt"));
        assertFalse(matches("file{1..3}.txt", "file10.txt"));
        assertTrue(matches("file{3..1}.txt", "file2.txt"));
        assertTrue(matches("file{-1..1}.txt", "file-1.txt"));
        assertTrue(matches("file{-1..1}.txt", "file0.txt"));
        assertFalse(matches("file{-1..1}.txt", "file-2.txt"));
    }

    @Test
    @DisplayName("a numeric range is limited in size and in the length of its bounds")
    void numericRangeLimits() {
        assertTrue(matches("{0..999}", "999"));
        assertThrows(IllegalArgumentException.class, () -> Glob.compile("{0..1000}"));
        assertThrows(IllegalArgumentException.class, () -> Glob.compile("{1..1000000000000000}"));
    }

    @Test
    @DisplayName("a backslash makes the next character literal, including * ? [ { and the backslash itself")
    void escapes() {
        assertTrue(matches("file\\*.txt", "file*.txt"));
        assertFalse(matches("file\\*.txt", "filea.txt"));
        assertTrue(matches("what\\?.txt", "what?.txt"));
        assertFalse(matches("what\\?.txt", "whatx.txt"));
        assertTrue(matches("a\\[b.txt", "a[b.txt"));
        assertTrue(matches("\\{x\\}", "{x}"));
        assertTrue(matches("a\\\\b", "a\\b"));
    }

    @Test
    @DisplayName("** crosses directories, * stops at a slash")
    void starAndDoubleStar() {
        assertTrue(matches("src/*.java", "src/A.java"));
        assertFalse(matches("src/*.java", "src/dir/A.java"));
        assertTrue(matches("src/**.java", "src/A.java"));
        assertTrue(matches("src/**.java", "src/dir/A.java"));
    }

    @Test
    @DisplayName("a glob without a slash matches at any depth, a leading slash anchors it to the .editorconfig")
    void anchoring() {
        assertTrue(matches("*.java", "a/b/C.java"));
        assertTrue(matches("/src/*.java", "src/A.java"));
        assertFalse(matches("/src/*.java", "other/src/A.java"));
    }

    @Test
    @DisplayName("a glob longer than 256 characters or compiling to a huge program is rejected")
    void sizeLimits() {
        assertThrows(IllegalArgumentException.class, () -> Glob.compile("a".repeat(257)));
        var tenRanges = "{0..999}".repeat(10);
        assertThrows(IllegalArgumentException.class, () -> Glob.compile(tenRanges));
    }
}
