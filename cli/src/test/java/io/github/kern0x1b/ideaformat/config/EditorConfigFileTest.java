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
        assertTrue(EditorConfigFile.globToPattern("*.{java,kt}").matcher("A.kt").matches());
        assertFalse(EditorConfigFile.globToPattern("*.{java,kt}").matcher("A.xml").matches());
        assertTrue(EditorConfigFile.globToPattern("src/**.java").matcher("src/a/b/C.java").matches());
        assertTrue(EditorConfigFile.globToPattern("*.java").matcher("a/B.java").matches(),
                "a glob without a slash matches at any depth");
        assertFalse(EditorConfigFile.globToPattern("src/*.java").matcher("src/a/B.java").matches(),
                "a single * does not cross directories");
    }

    @Test
    @DisplayName("a glob with too many wildcards is refused")
    void hostileGlobIsRefused() {
        var glob = "*a".repeat(40);

        assertThrows(IllegalArgumentException.class, () -> EditorConfigFile.globToPattern(glob));
    }

    @Test
    @DisplayName("a choice costs one plus its largest alternative, not the sum of its alternatives")
    void globComplexityOfAlternatives() {
        assertEquals(2, EditorConfigFile.globComplexity("{*.ant,*.fxml,*.xml,*.xsd}"));
        assertEquals(5, EditorConfigFile.globComplexity("*a**b{c*,d}*"));
        // nesting: the outer choice, then the dearer alternative {b*,c*d*} (one for the choice, two stars)
        assertEquals(4, EditorConfigFile.globComplexity("{a*,{b*,c*d*}}"));
        assertEquals(1, EditorConfigFile.globComplexity("{1..3}"));
        // an unmatched brace, an escaped brace and an escaped star are literal text: the stars after them still count
        assertEquals(3, EditorConfigFile.globComplexity("{*a*b*"));
        assertEquals(2, EditorConfigFile.globComplexity("\\{*a*"));
        assertEquals(2, EditorConfigFile.globComplexity("\\**[*]a*"));
        assertEquals(0, EditorConfigFile.globComplexity("a\\{b\\}"));
    }

    @Test
    @DisplayName("an unmatched brace is literal text in the pattern")
    void unmatchedBraceIsLiteral() {
        var pattern = EditorConfigFile.globToPattern("a{b");
        assertTrue(pattern.matcher("a{b").matches());
        assertFalse(pattern.matcher("ab").matches());
        var afterGroup = EditorConfigFile.globToPattern("{x,y}{z");
        assertTrue(afterGroup.matcher("y{z").matches());
        var escaped = EditorConfigFile.globToPattern("a\\{b,c\\}");
        assertTrue(escaped.matcher("a{b,c}").matches());
    }

    @Test
    @DisplayName("nested choices match every combination")
    void nestedChoices() {
        var pattern = EditorConfigFile.globToPattern("{a,{b,c}d}.x");
        assertTrue(pattern.matcher("a.x").matches());
        assertTrue(pattern.matcher("bd.x").matches());
        assertTrue(pattern.matcher("cd.x").matches());
        assertFalse(pattern.matcher("b.x").matches());
    }

    @Test
    @DisplayName("pathological globs are refused by the one complexity budget, whatever mix they use")
    void pathologicalGlobsAreRefused() {
        for (var glob : new String[] {
                "{a,a}".repeat(20) + "b",
                "*a".repeat(20),
                "{*a,b*}".repeat(12),
                "{{{{{{{{{{{{{{{{{{{{a,b},c},d},e},f},g},h},i},j},k},l},m},n},o},p},q},r},s},t}",
                "a/" + "{*,**}".repeat(10),
                "x".repeat(300)}) {
            assertThrows(IllegalArgumentException.class, () -> EditorConfigFile.globToPattern(glob), glob);
        }
        // the real monorepo glob stays well inside the budget
        EditorConfigFile.globToPattern("{*.ant,*.fxml,*.jhm,*.jnlp,*.jrxml,*.rng,*.tld,*.wsdl,*.xml,*.xsd,*.xsl,*.xslt}");
    }

    @Test
    @DisplayName("an escaped comma, brace or a bracket class never splits or closes a {a,b} choice")
    void alternativesAreSplitTheSameWayEverywhere() {
        // the escaped comma is part of the first alternative, so the choice is "a,b" or "c"
        var escapedComma = EditorConfigFile.globToPattern("{a\\,b,c}");
        assertTrue(escapedComma.matcher("a,b").matches());
        assertTrue(escapedComma.matcher("c").matches());
        assertFalse(escapedComma.matcher("a").matches());
        assertFalse(escapedComma.matcher("b").matches());
        // the escaped brace does not close the choice
        var escapedBrace = EditorConfigFile.globToPattern("{a\\},b}");
        assertTrue(escapedBrace.matcher("a}").matches());
        assertTrue(escapedBrace.matcher("b").matches());
        // a comma and a closing brace inside a character class are literal
        var classWithComma = EditorConfigFile.globToPattern("{[,]a,b}");
        assertTrue(classWithComma.matcher(",a").matches());
        assertTrue(classWithComma.matcher("b").matches());
        assertFalse(classWithComma.matcher("a").matches());
        var classWithBrace = EditorConfigFile.globToPattern("{[}]a,b}");
        assertTrue(classWithBrace.matcher("}a").matches());
        assertTrue(classWithBrace.matcher("b").matches());
        // the wildcard count reads the same alternatives: "a\\,*" is one alternative with one wildcard
        assertEquals(2, EditorConfigFile.globComplexity("{a\\,*,b}"));
        assertEquals(2, EditorConfigFile.globComplexity("{[,]*,b}"));
        assertEquals(3, EditorConfigFile.globComplexity("{a*,b}*"));
    }
}
