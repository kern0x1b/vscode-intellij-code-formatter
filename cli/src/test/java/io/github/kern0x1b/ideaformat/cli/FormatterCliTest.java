package io.github.kern0x1b.ideaformat.cli;

import io.github.kern0x1b.ideaformat.config.CodeStyleLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End-to-end tests of the command line: reference fixtures formatted by IntelliJ itself
 * (taken from intellij-community, see reference/README.md), failure modes and the check mode.
 */
@DisplayName("Formatter CLI")
class FormatterCliTest {

    private static final Path REFERENCE = Path.of("src/test/resources/reference");
    private static final String UGLY = "class A{void m(){int x=1;}}\n";

    @TempDir
    Path workDir;

    private final ByteArrayOutputStream stdout = new ByteArrayOutputStream();
    private final ByteArrayOutputStream stderr = new ByteArrayOutputStream();

    @BeforeEach
    void forgetPreviouslyLoadedStyle() {
        CodeStyleLoader.reset();
    }

    private int runWithDiff(String diff, String... args) {
        var cli = new FormatterCli(new PrintStream(stdout, true, StandardCharsets.UTF_8),
                new PrintStream(stderr, true, StandardCharsets.UTF_8));
        return cli.run(args, new BufferedReader(new StringReader(diff)));
    }

    private int run(String... args) {
        var cli = new FormatterCli(new PrintStream(stdout, true, StandardCharsets.UTF_8),
                new PrintStream(stderr, true, StandardCharsets.UTF_8));
        return cli.run(args, new BufferedReader(new StringReader("")));
    }

    private static Stream<Path> fixtures(String kind) throws IOException {
        try (var dirs = Files.list(REFERENCE.resolve(kind))) {
            return dirs.filter(Files::isDirectory).sorted().toList().stream();
        }
    }

    static Stream<Path> defaultFixtures() throws IOException {
        return fixtures("default");
    }

    static Stream<Path> editorconfigFixtures() throws IOException {
        return fixtures("editorconfig");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("defaultFixtures")
    @DisplayName("matches IntelliJ output with the default style")
    void defaultStyleMatchesReference(Path fixture) throws IOException {
        var file = Files.copy(fixture.resolve("before.java"), workDir.resolve("Sample.java"));

        assertEquals(0, run("--default-style", file.toString()), stderr.toString());

        assertEquals(Files.readString(fixture.resolve("after.java")), Files.readString(file));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("editorconfigFixtures")
    @DisplayName("matches IntelliJ output with ij_* keys from .editorconfig")
    void editorconfigMatchesReference(Path fixture) throws IOException {
        Files.copy(fixture.resolve(".editorconfig"), workDir.resolve(".editorconfig"));
        var file = Files.copy(fixture.resolve("before.java"), workDir.resolve("Sample.java"));

        assertEquals(0, run(file.toString()), stderr.toString());

        assertEquals(Files.readString(fixture.resolve("after.java")), Files.readString(file));
    }

    @Test
    @DisplayName("--editorconfig-for takes the .editorconfig of another path, so a temp copy is styled like the real file")
    void editorconfigLookupUsesGivenPath() throws IOException {
        var projectDir = Files.createDirectory(workDir.resolve("project"));
        var scratchDir = Files.createDirectory(workDir.resolve("scratch"));
        Files.writeString(projectDir.resolve(".editorconfig"), "root = true\n[*.java]\nindent_style = space\nindent_size = 2\n");
        var realFile = projectDir.resolve("A.java");
        var tempCopy = Files.writeString(scratchDir.resolve("A.java"), UGLY);

        assertEquals(FormatterCli.EXIT_ERROR, run(tempCopy.toString()));
        assertEquals(0, run("--editorconfig-for", realFile.toString(), tempCopy.toString()), stderr.toString());

        assertTrue(Files.readString(tempCopy).contains("\n  "), Files.readString(tempCopy));
    }

    @Test
    @DisplayName("no style at all fails and leaves the file untouched")
    void missingStyleFailsInsteadOfFormattingWithDefaults() throws IOException {
        var file = Files.writeString(workDir.resolve("A.java"), UGLY);

        assertEquals(FormatterCli.EXIT_ERROR, run(file.toString()));

        assertTrue(stderr.toString().contains("no code style"), stderr.toString());
        assertEquals(UGLY, Files.readString(file));
    }

    @Test
    @DisplayName("missing --style file fails and leaves the file untouched")
    void missingStyleFileFails() throws IOException {
        var file = Files.writeString(workDir.resolve("A.java"), UGLY);

        assertEquals(FormatterCli.EXIT_ERROR, run("--style", workDir.resolve("none.xml").toString(), file.toString()));

        assertEquals(UGLY, Files.readString(file));
    }

    @Test
    @DisplayName("malformed --style XML fails and leaves the file untouched")
    void malformedStyleFileFails() throws IOException {
        var file = Files.writeString(workDir.resolve("A.java"), UGLY);
        var style = Files.writeString(workDir.resolve("broken.xml"), "<code_scheme><oops");

        assertEquals(FormatterCli.EXIT_ERROR, run("--style", style.toString(), file.toString()));

        assertEquals(UGLY, Files.readString(file));
    }

    @Test
    @DisplayName("--style XML is applied")
    void styleXmlIsApplied() throws IOException {
        var file = Files.writeString(workDir.resolve("A.java"), UGLY);
        var style = Files.writeString(workDir.resolve("style.xml"), """
                <code_scheme name="Project" version="173">
                  <codeStyleSettings language="JAVA">
                    <option name="CLASS_BRACE_STYLE" value="2" />
                    <indentOptions><option name="INDENT_SIZE" value="2" /></indentOptions>
                  </codeStyleSettings>
                </code_scheme>
                """);

        assertEquals(0, run("--style", style.toString(), "--no-editorconfig", file.toString()), stderr.toString());

        assertEquals("class A\n{\n  void m() {\n    int x = 1;\n  }\n}\n", Files.readString(file));
    }

    @Test
    @DisplayName("--check prints file:line, exits 1 and does not write")
    void checkReportsDifferencesWithoutWriting() throws IOException {
        var file = Files.writeString(workDir.resolve("A.java"), UGLY);

        assertEquals(FormatterCli.EXIT_DIFFERENCES, run("--check", "--default-style", file.toString()));

        assertTrue(stdout.toString().contains(file + ":1"), stdout.toString());
        assertEquals(UGLY, Files.readString(file));
    }

    @Test
    @DisplayName("--check exits 0 for formatted code")
    void checkPassesOnFormattedCode() throws IOException {
        var file = Files.writeString(workDir.resolve("A.java"), "class A {\n}\n");

        assertEquals(FormatterCli.EXIT_OK, run("--check", "--default-style", file.toString()), stdout.toString());
    }

    @Test
    @DisplayName("several files in one run, each with its own line range")
    void formatsSeveralFilesWithRanges() throws IOException {
        var source = "class %s {\n  void a(){int  x=1;}\n  void b(){int  y=2;}\n}\n";
        var first = Files.writeString(workDir.resolve("First.java"), source.formatted("First"));
        var second = Files.writeString(workDir.resolve("Second.java"), source.formatted("Second"));

        assertEquals(0, run("--default-style", first + ":2", second.toString()), stderr.toString());

        var firstText = Files.readString(first);
        assertTrue(firstText.contains("int x = 1;"), firstText);
        assertTrue(firstText.contains("void b(){int  y=2;}"), "line outside the range must stay: " + firstText);
        assertTrue(Files.readString(second).contains("int y = 2;"));
    }

    @Test
    @DisplayName("every differing file is reported")
    void checkReportsEveryFile() throws IOException {
        var first = Files.writeString(workDir.resolve("A.java"), UGLY);
        var second = Files.writeString(workDir.resolve("B.java"), UGLY.replace("class A", "class B"));

        var exit = run("--check", "--default-style", first.toString(), second.toString());

        assertEquals(FormatterCli.EXIT_DIFFERENCES, exit);
        assertTrue(stdout.toString().contains("A.java:1"));
        assertTrue(stdout.toString().contains("B.java:1"));
    }

    @Test
    @DisplayName("--diff with nothing to format is a success, not an error")
    void emptyDiffIsNotAnError() {
        var onlyDeletions = "--- a/A.java\n+++ b/A.java\n@@ -3,2 +2,0 @@\n-x\n-y\n";
        var onlyDocs = "--- a/README.md\n+++ b/README.md\n@@ -1 +1 @@\n+text\n";

        assertEquals(0, runWithDiff("", "--check", "--diff", "--default-style"), stderr.toString());
        assertEquals(0, runWithDiff(onlyDeletions, "--check", "--diff", "--default-style"), stderr.toString());
        assertEquals(0, runWithDiff(onlyDocs, "--check", "--diff", "--default-style"), stderr.toString());
    }

    @Test
    @DisplayName("a byte order mark is kept and is not formatted as code")
    void keepsByteOrderMark() throws IOException {
        var file = workDir.resolve("B.java");
        Files.writeString(file, "\uFEFF" + UGLY, StandardCharsets.UTF_8);

        assertEquals(0, run("--default-style", file.toString()), stderr.toString());

        assertEquals("\uFEFFclass A {\n    void m() {\n        int x = 1;\n    }\n}\n", Files.readString(file));
    }

    @Test
    @DisplayName("a file that is not UTF-8 is reported as such")
    void reportsInvalidUtf8() throws IOException {
        var file = workDir.resolve("C.java");
        Files.write(file, new byte[] {'c', 'l', 'a', 's', 's', ' ', (byte) 0xE4, '{', '}'});

        assertEquals(2, run("--default-style", file.toString()));

        assertTrue(stderr.toString().contains("not valid UTF-8"), stderr.toString());
    }

    @Test
    @DisplayName("a broken .editorconfig is an error (exit 2), not 'formatting differs' (exit 1)")
    void brokenEditorConfigIsAnError() throws IOException {
        Files.writeString(workDir.resolve(".editorconfig"), "root = true\n[*.java\nindent_size = 2\n");
        var file = Files.writeString(workDir.resolve("D.java"), UGLY);

        assertEquals(2, run("--check", file.toString()));

        assertTrue(stderr.toString().contains("cannot parse line"), stderr.toString());
    }

    @Test
    @DisplayName("an .editorconfig value the IDE cannot read is an error naming the key")
    void invalidEditorConfigValueIsAnError() throws IOException {
        Files.writeString(workDir.resolve(".editorconfig"), "root = true\n[*.java]\nindent_size = 2\nij_java_keep_blank_lines_in_code = zzz\n");
        var file = Files.writeString(workDir.resolve("E.java"), UGLY);

        assertEquals(2, run("--check", file.toString()));

        assertTrue(stderr.toString().contains("invalid value 'zzz' for ij_java_keep_blank_lines_in_code"), stderr.toString());
    }

    @Test
    @DisplayName("a byte order mark in .editorconfig does not hide its first line")
    void editorConfigWithByteOrderMark() throws IOException {
        Files.writeString(workDir.resolve(".editorconfig"), "\uFEFFroot = true\n[*.java]\nindent_size = 2\n");
        var file = Files.writeString(workDir.resolve("F.java"), UGLY);

        assertEquals(0, run(file.toString()), stderr.toString());

        assertEquals("class A {\n  void m() {\n    int x = 1;\n  }\n}\n", Files.readString(file));
    }

    @Test
    @DisplayName("a file named with and without a range is formatted completely")
    void wholeFileWinsOverRange() throws IOException {
        var file = Files.writeString(workDir.resolve("G.java"), "class A {\nint  a ;\nint  b ;\n}\n");

        assertEquals(0, run("--default-style", file + ":2-2", file.toString()), stderr.toString());

        assertEquals("class A {\n    int a;\n    int b;\n}\n", Files.readString(file));
    }

    @Test
    @DisplayName("indent_size = tab and max_line_length = off, valid in EditorConfig, are accepted")
    void acceptsSpecificationKeywords() throws IOException {
        Files.writeString(workDir.resolve(".editorconfig"),
                "root = true\n[*.java]\nindent_style = tab\nindent_size = tab\nmax_line_length = off\n");
        var file = Files.writeString(workDir.resolve("H.java"), UGLY);

        assertEquals(0, run(file.toString()), stderr.toString());

        assertEquals("class A {\n\tvoid m() {\n\t\tint x = 1;\n\t}\n}\n", Files.readString(file));
    }

    @Test
    @DisplayName("a glob with many ** groups is rejected instead of hanging")
    void rejectsPathologicalGlob() throws IOException {
        Files.writeString(workDir.resolve(".editorconfig"), "root = true\n[**a**a**a**a**a**ab]\nindent_size = 2\n");
        var file = Files.writeString(workDir.resolve("I.java"), UGLY);

        assertEquals(2, run("--default-style", file.toString()));

        assertTrue(stderr.toString().contains("Too many ** wildcards"), stderr.toString());
    }
}
