package io.github.kern0x1b.ideaformat.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName(".editorconfig lookup")
class EditorConfigFileTest {

    @TempDir
    Path root;

    private Path write(String relativePath, String content) throws IOException {
        var path = root.resolve(relativePath);
        Files.createDirectories(path.getParent());
        return Files.writeString(path, content);
    }

    @Test
    @DisplayName("section masks select files, later sections win")
    void sectionsApplyByMaskInOrder() throws IOException {
        write(".editorconfig", """
                root = true
                [*]
                indent_size = 2
                [*.java]
                indent_size = 8
                ij_java_class_brace_style = next_line
                [*.xml]
                indent_size = 3
                """);
        var file = write("src/A.java", "");

        var properties = EditorConfigFile.propertiesFor(file);

        assertEquals("8", properties.get("indent_size"));
        assertEquals("next_line", properties.get("ij_java_class_brace_style"));
    }

    @Test
    @DisplayName("a nested file overrides the parent and root = true stops the search")
    void nestedFilesAndRoot() throws IOException {
        write(".editorconfig", "[*.java]\nindent_size = 2\nmax_line_length = 100\n");
        write("module/.editorconfig", "root = true\n[*.java]\nindent_size = 4\n");
        write("other/.editorconfig", "[*.java]\nindent_size = 4\n");

        var rooted = EditorConfigFile.propertiesFor(write("module/A.java", ""));
        var inherited = EditorConfigFile.propertiesFor(write("other/B.java", ""));

        assertEquals("4", rooted.get("indent_size"));
        assertFalse(rooted.containsKey("max_line_length"));
        assertEquals("4", inherited.get("indent_size"));
        assertEquals("100", inherited.get("max_line_length"));
    }

    @Test
    @DisplayName("unset removes an inherited property")
    void unsetRemovesProperty() throws IOException {
        write(".editorconfig", "[*.java]\nmax_line_length = 100\n");
        write("sub/.editorconfig", "[*.java]\nmax_line_length = unset\n");

        var properties = EditorConfigFile.propertiesFor(write("sub/A.java", ""));

        assertFalse(properties.containsKey("max_line_length"));
    }

    @Test
    @DisplayName("braces, alternatives and ** globs match like EditorConfig")
    void globSyntax() {
        assertTrue(Glob.compile("*.{java,kt}").matches("A.kt"));
        assertFalse(Glob.compile("*.{java,kt}").matches("A.xml"));
        assertTrue(Glob.compile("src/**.java").matches("src/a/b/C.java"));
        assertTrue(Glob.compile("*.java").matches("a/B.java"),
                "a glob without a slash matches at any depth");
        assertFalse(Glob.compile("src/*.java").matches("src/a/B.java"),
                "a single * does not cross directories");
    }

    @Test
    @DisplayName("an unmatched brace is literal text in the pattern")
    void unmatchedBraceIsLiteral() {
        var pattern = Glob.compile("a{b");
        assertTrue(pattern.matches("a{b"));
        assertFalse(pattern.matches("ab"));
        var afterGroup = Glob.compile("{x,y}{z");
        assertTrue(afterGroup.matches("y{z"));
        var escaped = Glob.compile("a\\{b,c\\}");
        assertTrue(escaped.matches("a{b,c}"));
    }

    @Test
    @DisplayName("nested choices match every combination")
    void nestedChoices() {
        var pattern = Glob.compile("{a,{b,c}d}.x");
        assertTrue(pattern.matches("a.x"));
        assertTrue(pattern.matches("bd.x"));
        assertTrue(pattern.matches("cd.x"));
        assertFalse(pattern.matches("b.x"));
    }

    @Test
    @DisplayName("globs that make a backtracking matcher hang are matched in linear time")
    void pathologicalGlobsAreMatchedFast() {
        var reportedGlob = "**a**a**a**a**a**a**b";
        var longName = "a".repeat(130) + ".java";
        for (var glob : new String[] {
                reportedGlob,
                "{a,a}".repeat(20) + "b",
                "*a".repeat(40) + "b",
                "{*a,b*}".repeat(12) + "z",
                "a/" + "{*,**}".repeat(10) + "b",
                "{{{{{{{{{{{{{{{{{{{{a,b},c},d},e},f},g},h},i},j},k},l},m},n},o},p},q},r},s},t}" + "*".repeat(30) + "b"}) {
            var compiled = Glob.compile(glob);
            var started = System.nanoTime();
            assertFalse(compiled.matches(longName), glob);
            assertFalse(compiled.matches("a/".repeat(60) + longName), glob);
            assertTrue(System.nanoTime() - started < 1_000_000_000L, glob + " took too long");
        }
        // and it still finds the match when there is one
        assertTrue(Glob.compile(reportedGlob).matches("a".repeat(100) + "b"));
    }

    @Test
    @DisplayName("the reported hostile .editorconfig is read within a second for a 130-character file name")
    void hostileEditorConfigIsReadWithinASecond() throws IOException {
        write(".editorconfig", "root = true\n[**a**a**a**a**a**a**b]\nindent_size = 2\n");
        var file = write("a".repeat(130) + ".java", "");

        var started = System.nanoTime();
        var properties = EditorConfigFile.propertiesFor(file);

        assertTrue(System.nanoTime() - started < 1_000_000_000L);
        assertFalse(properties.containsKey("indent_size"));
    }

    @Test
    @DisplayName("a glob longer than 256 characters is refused")
    void tooLongGlobIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> Glob.compile("x".repeat(300)));
    }

    @Test
    @DisplayName("the real monorepo glob, character classes, ranges and ? behave like EditorConfig")
    void ordinaryGlobs() {
        var monorepo = Glob.compile("{*.ant,*.fxml,*.jhm,*.jnlp,*.jrxml,*.rng,*.tld,*.wsdl,*.xml,*.xsd,*.xsl,*.xslt}");
        assertTrue(monorepo.matches("conf/pom.xml"));
        assertFalse(monorepo.matches("conf/pom.xmlx"));
        assertTrue(Glob.compile("file[0-9].txt").matches("file7.txt"));
        assertFalse(Glob.compile("file[0-9].txt").matches("fileA.txt"));
        assertTrue(Glob.compile("file[!0-9].txt").matches("fileA.txt"));
        assertTrue(Glob.compile("a?c").matches("abc"));
        assertFalse(Glob.compile("a?c").matches("a/c"));
        assertTrue(Glob.compile("{1..3}.txt").matches("2.txt"));
        assertFalse(Glob.compile("{1..3}.txt").matches("4.txt"));
        assertTrue(Glob.compile("{-2..2}").matches("-1"));
        assertTrue(Glob.compile("/src/*.java").matches("src/A.java"));
        assertFalse(Glob.compile("/src/*.java").matches("x/src/A.java"));
        assertTrue(Glob.compile("*").matches("A.java"));
        assertTrue(Glob.compile("a\\*b").matches("a*b"));
        assertFalse(Glob.compile("a\\*b").matches("axb"));
        assertThrows(IllegalArgumentException.class, () -> Glob.compile("[]"));
        assertThrows(IllegalArgumentException.class, () -> Glob.compile("[z-a]"));
        assertThrows(IllegalArgumentException.class, () -> Glob.compile("{1..5000}"));
    }

    @Test
    @DisplayName("a range whose size overflows a long, and a glob that compiles to a huge program, are refused")
    void rangeOverflowAndProgramSizeAreBounded() {
        assertThrows(IllegalArgumentException.class, () -> Glob.compile("{-9223372036854775808..9223372036854775807}"));
        assertThrows(IllegalArgumentException.class, () -> Glob.compile("{0..9223372036854775807}"));
        assertThrows(IllegalArgumentException.class, () -> Glob.compile("{-999999999999999999..999999999999999999}"));
        assertThrows(IllegalArgumentException.class, () -> Glob.compile("{1..999}".repeat(30)));
        // a range of exactly 1000 members, at the limit, is still accepted
        assertTrue(Glob.compile("{1000..1999}").matches("1999"));
        assertTrue(Glob.compile("{1..999}").matches("999"));
    }

    @Test
    @DisplayName("an escaped comma, brace or a bracket class never splits or closes a {a,b} choice")
    void alternativesAreSplitTheSameWayEverywhere() {
        // the escaped comma is part of the first alternative, so the choice is "a,b" or "c"
        var escapedComma = Glob.compile("{a\\,b,c}");
        assertTrue(escapedComma.matches("a,b"));
        assertTrue(escapedComma.matches("c"));
        assertFalse(escapedComma.matches("a"));
        assertFalse(escapedComma.matches("b"));
        // the escaped brace does not close the choice
        var escapedBrace = Glob.compile("{a\\},b}");
        assertTrue(escapedBrace.matches("a}"));
        assertTrue(escapedBrace.matches("b"));
        // a comma and a closing brace inside a character class are literal
        var classWithComma = Glob.compile("{[,]a,b}");
        assertTrue(classWithComma.matches(",a"));
        assertTrue(classWithComma.matches("b"));
        assertFalse(classWithComma.matches("a"));
        var classWithBrace = Glob.compile("{[}]a,b}");
        assertTrue(classWithBrace.matches("}a"));
        assertTrue(classWithBrace.matches("b"));
    }
}
