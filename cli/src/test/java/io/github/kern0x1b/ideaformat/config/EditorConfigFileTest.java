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

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("alternatives in braces count as the largest one, not as their sum")
    void wildcardGroupsOfAlternatives() {
        org.junit.jupiter.api.Assertions.assertEquals(1, EditorConfigFile.wildcardGroups("{*.ant,*.fxml,*.xml,*.xsd}"));
        org.junit.jupiter.api.Assertions.assertEquals(4, EditorConfigFile.wildcardGroups("*a**b{c*,d}*"));
        org.junit.jupiter.api.Assertions.assertEquals(2, EditorConfigFile.wildcardGroups("{a*,{b*,c*d*}}"));
        org.junit.jupiter.api.Assertions.assertEquals(0, EditorConfigFile.wildcardGroups("{1..3}"));
        // an unmatched brace, an escaped brace and an escaped star are literal text: the stars after them still count
        org.junit.jupiter.api.Assertions.assertEquals(3, EditorConfigFile.wildcardGroups("{*a*b*"));
        org.junit.jupiter.api.Assertions.assertEquals(2, EditorConfigFile.wildcardGroups("\\{*a*"));
        org.junit.jupiter.api.Assertions.assertEquals(2, EditorConfigFile.wildcardGroups("\\**[*]a*"));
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
        org.junit.jupiter.api.Assertions.assertEquals(1, EditorConfigFile.wildcardGroups("{a\\,*,b}"));
        org.junit.jupiter.api.Assertions.assertEquals(1, EditorConfigFile.wildcardGroups("{[,]*,b}"));
        org.junit.jupiter.api.Assertions.assertEquals(2, EditorConfigFile.wildcardGroups("{a*,b}*"));
    }
}
