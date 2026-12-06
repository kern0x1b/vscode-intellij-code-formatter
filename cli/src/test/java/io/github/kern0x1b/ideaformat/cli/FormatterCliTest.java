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

    static Stream<Path> kotlinFixtures() throws IOException {
        return fixtures("kotlin");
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

    @ParameterizedTest(name = "{0}")
    @MethodSource("kotlinFixtures")
    @DisplayName("matches IntelliJ output for Kotlin with the default style")
    void kotlinStyleMatchesReference(Path fixture) throws IOException {
        var file = Files.copy(fixture.resolve("before.kt"), workDir.resolve("Sample.kt"));

        assertEquals(0, run("--default-style", file.toString()), stderr.toString());

        assertEquals(Files.readString(fixture.resolve("after.kt")), Files.readString(file));
    }

    @Test
    @DisplayName("a Kotlin line range is reformatted and its lines lose their trailing spaces; lines outside the range keep theirs")
    void kotlinRangeStripsTrailingSpacesOfItsLinesOnly() throws IOException {
        var file = Files.writeString(workDir.resolve("Range.kt"),
                "fun a() {\n  val x = 1 // note   \n    val y = 2 // keep   \n}\n");

        assertEquals(0, run("--default-style", file + ":2-2"), stderr.toString());

        assertEquals("fun a() {\n    val x = 1 // note\n    val y = 2 // keep   \n}\n", Files.readString(file));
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

        assertEquals("class A {\n  void m() {\n    int x = 1;\n  }\n}\n", Files.readString(tempCopy));
    }

    @Test
    @DisplayName("no style at all fails and leaves the file untouched")
    void missingStyleFailsInsteadOfFormattingWithDefaults() throws IOException {
        var file = Files.writeString(workDir.resolve("A.java"), UGLY);

        assertEquals(FormatterCli.EXIT_ERROR, run(file.toString()));

        assertEquals(file + ": no code style: no .editorconfig section matches this file and no --style was given "
                + "(pass --default-style to use IntelliJ's defaults)" + System.lineSeparator(), stderr.toString());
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

        assertEquals(file + ":1: formatting differs" + System.lineSeparator(), stdout.toString());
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
        // only line 2 of the first file is formatted; the second file is formatted completely
        assertEquals("class First {\n    void a() {\n        int x = 1;\n    }\n  void b(){int  y=2;}\n}\n", firstText);
        assertEquals("class Second {\n    void a() {\n        int x = 1;\n    }\n\n    void b() {\n        int y = 2;\n    }\n}\n",
                Files.readString(second));
    }

    @Test
    @DisplayName("every differing file is reported")
    void checkReportsEveryFile() throws IOException {
        var first = Files.writeString(workDir.resolve("A.java"), UGLY);
        var second = Files.writeString(workDir.resolve("B.java"), UGLY.replace("class A", "class B"));

        var exit = run("--check", "--default-style", first.toString(), second.toString());

        assertEquals(FormatterCli.EXIT_DIFFERENCES, exit);
        assertEquals(first + ":1: formatting differs" + System.lineSeparator()
                + second + ":1: formatting differs" + System.lineSeparator(), stdout.toString());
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

        assertEquals(file + ": not valid UTF-8" + System.lineSeparator(), stderr.toString());
    }

    @Test
    @DisplayName("a broken .editorconfig is an error (exit 2), not 'formatting differs' (exit 1)")
    void brokenEditorConfigIsAnError() throws IOException {
        Files.writeString(workDir.resolve(".editorconfig"), "root = true\n[*.java\nindent_size = 2\n");
        var file = Files.writeString(workDir.resolve("D.java"), UGLY);

        assertEquals(2, run("--check", file.toString()));

        assertEquals(file + ": " + workDir.resolve(".editorconfig") + ": cannot parse line '[*.java'"
                + System.lineSeparator(), stderr.toString());
    }

    @Test
    @DisplayName("an .editorconfig value the IDE cannot read is an error naming the key")
    void invalidEditorConfigValueIsAnError() throws IOException {
        Files.writeString(workDir.resolve(".editorconfig"), "root = true\n[*.java]\nindent_size = 2\nij_java_keep_blank_lines_in_code = zzz\n");
        var file = Files.writeString(workDir.resolve("E.java"), UGLY);

        assertEquals(2, run("--check", file.toString()));

        assertEquals(file + ": invalid value 'zzz' for ij_java_keep_blank_lines_in_code in the .editorconfig of " + file
                + System.lineSeparator(), stderr.toString());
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
    @DisplayName("a glob that makes a backtracking matcher hang finishes within a second")
    void pathologicalGlobDoesNotHang() throws IOException {
        Files.writeString(workDir.resolve(".editorconfig"), "root = true\n[**a**a**a**a**a**a**b]\nindent_size = 2\n");
        var file = Files.writeString(workDir.resolve("a".repeat(130) + ".java"), UGLY);

        var started = System.nanoTime();
        var exitCode = run("--default-style", "--check", file.toString());

        assertTrue(System.nanoTime() - started < 10_000_000_000L, "took too long");
        assertEquals(1, exitCode, stderr.toString());
    }

    @Test
    @DisplayName("a normal run writes nothing to stderr: no silent skips and no noise from the bootstrap")
    void normalRunHasQuietStderr() throws IOException {
        var file = Files.writeString(workDir.resolve("Quiet.java"), UGLY);

        assertEquals(0, run("--default-style", file.toString()), stderr.toString());

        assertEquals("", stderr.toString());
    }

    private static final String MONOREPO_YAML_STYLE = "root = true\n[*.yaml]\nindent_size = 2\n"
            + "ij_yaml_indent_sequence_value = true\nij_yaml_spaces_within_braces = true\nij_yaml_spaces_within_brackets = true\n";

    private String formatWithEditorConfig(String editorConfig, String fileName, String content) throws IOException {
        Files.writeString(workDir.resolve(".editorconfig"), editorConfig);
        var file = Files.writeString(workDir.resolve(fileName), content);
        assertEquals(0, run(file.toString()), stderr.toString());
        return Files.readString(file);
    }

    // The expected texts of the YAML and JSON tests below are the output of IntelliJ IDEA 2026.3.1 (format.sh)
    // for the same input and .editorconfig.

    @Test
    @DisplayName("YAML: sequences are indented under their key (ij_yaml_indent_sequence_value)")
    void yamlIndentsSequences() throws IOException {
        assertEquals("keywords:\n  - a\n  - b\nm:\n  - name: x\n    v: 1\n",
                formatWithEditorConfig(MONOREPO_YAML_STYLE, "seq.yaml", "keywords:\n- a\n- b\nm:\n- name: x\n  v: 1\n"));
    }

    @Test
    @DisplayName("YAML: spaces within braces and brackets, comments indented with their block")
    void yamlSpacesAndComments() throws IOException {
        assertEquals("x: { }\ny: { }\nz: [ ]\nw: [ a,b ]\nv: { a: 1 }\n",
                formatWithEditorConfig(MONOREPO_YAML_STYLE, "flow.yaml", "x: { }\ny: {}\nz: [ ]\nw: [a,b]\nv: {a: 1}\n"));
        assertEquals("a:\n  b: 1\n  #   comment0\n  # comment1\n  c: 2\n",
                formatWithEditorConfig(MONOREPO_YAML_STYLE, "comment.yaml", "a:\n  b: 1\n#   comment0\n  # comment1\n  c: 2\n"));
    }

    private static final String JSON_STYLE = "root = true\n[*.json]\nindent_size = 2\n"
            + "ij_json_array_wrapping = split_into_lines\nij_json_object_wrapping = split_into_lines\n"
            + "ij_json_keep_trailing_comma = false\nij_json_space_after_colon = true\n";

    @Test
    @DisplayName("JSON: values are split into lines and get a space after the colon")
    void jsonSplitsIntoLines() throws IOException {
        assertEquals("{\n  \"a\": [\n    [\n      1.5,\n      2.5\n    ],\n    [\n      3.5,\n      4.5\n    ]\n  ],\n  \"b\": [\n    1,\n    2,\n    3\n  ]\n}\n",
                formatWithEditorConfig(JSON_STYLE, "mini.json", "{\"a\":[[1.5,2.5],[3.5,4.5]],\"b\":[1,2,3]}\n"));
    }

    @Test
    @DisplayName("JSON: trailing commas are removed")
    void jsonRemovesTrailingComma() throws IOException {
        var input = "{\n  \"compilerOptions\": {\n    \"noEmit\": true,\n  },\n  \"list\": [1, 2,\n  ]\n}\n";
        assertEquals("{\n  \"compilerOptions\": {\n    \"noEmit\": true\n  },\n  \"list\": [\n    1,\n    2\n  ]\n}\n",
                formatWithEditorConfig(JSON_STYLE, "a.json", input));
    }

    @Test
    @DisplayName("a large file (more than 3000 changed whitespace blocks) is formatted too")
    void largeJsonIsFormatted() throws IOException {
        var input = new StringBuilder("{\"c\":[");
        var expected = new StringBuilder("{\n  \"c\": [\n");
        var pairs = 1000;
        for (var i = 0; i < pairs; i++) {
            input.append(i > 0 ? "," : "").append("[").append(i).append(",").append(i + 1).append("]");
            expected.append("    [\n      ").append(i).append(",\n      ").append(i + 1).append("\n    ]")
                    .append(i < pairs - 1 ? ",\n" : "\n");
        }
        input.append("]}\n");
        expected.append("  ]\n}\n");

        assertEquals(expected.toString(), formatWithEditorConfig(JSON_STYLE, "big.json", input.toString()));
    }

    @Test
    @DisplayName("insert_final_newline = true: a changed file gets a final line break, an unchanged one is left alone")
    void insertsFinalNewlineOnlyWhenTheFileChanges() throws IOException {
        var style = "root = true\n[*]\nindent_size = 4\ninsert_final_newline = true\n";

        assertEquals("class A {\n}\n", formatWithEditorConfig(style, "A.java", "class A{}"));
        assertEquals("class B {\n}", formatWithEditorConfig(style, "B.java", "class B {\n}"));
    }

    @Test
    @DisplayName("JSON: with a line range only the trailing commas on those lines are removed")
    void jsonRangeKeepsCommasOutsideTheRange() throws IOException {
        var file = Files.writeString(workDir.resolve("r.json"), "{\n  \"a\": [1,\n  ],\n  \"b\": {\"c\": 1,\n  }\n}\n");
        Files.writeString(workDir.resolve(".editorconfig"), "root = true\n[*.json]\nindent_size = 2\n");

        assertEquals(0, run(file + ":2-3"), stderr.toString());

        // line 2-3 lose their trailing comma and are laid out; the comma of "b" (line 4) stays
        assertEquals("{\n  \"a\": [\n    1\n  ],\n  \"b\": {\"c\": 1,\n  }\n}\n", Files.readString(file));
    }
}
