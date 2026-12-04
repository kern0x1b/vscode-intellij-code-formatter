package io.github.kern0x1b.ideaformat.cli;

import io.github.kern0x1b.ideaformat.IdeaFormat;
import io.github.kern0x1b.ideaformat.config.CodeStyleLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every option and every usage error of the command line, with exact expected texts: a broken option must fail a test
 * (the options of the CLI are otherwise only used by the shell tests and the VS Code extension).
 */
@DisplayName("Command line options")
class CliOptionsTest {

    private static final String VERSION = "263.0.1";
    private static final String THREE_METHODS =
            "class A {\n  void a(){int  x=1;}\n  void b(){int  y=2;}\n  void c(){int  z=3;}\n}\n";
    private static final Path TABS_STYLE = Path.of("src/test/resources/code-style-tabs.xml");
    private static final String NL = System.lineSeparator();

    @TempDir
    Path workDir;

    private final ByteArrayOutputStream stdout = new ByteArrayOutputStream();
    private final ByteArrayOutputStream stderr = new ByteArrayOutputStream();

    @BeforeEach
    void forgetPreviouslyLoadedStyle() {
        CodeStyleLoader.reset();
    }

    private int run(String... args) {
        return runWithStdin("", args);
    }

    private int runWithStdin(String stdin, String... args) {
        return IdeaFormat.run(args, VERSION, new PrintStream(stdout, true, StandardCharsets.UTF_8),
                new PrintStream(stderr, true, StandardCharsets.UTF_8), new BufferedReader(new StringReader(stdin)));
    }

    private Path write(String name, String content) throws IOException {
        return Files.writeString(workDir.resolve(name), content);
    }

    @Test
    @DisplayName("--lines formats only the given lines of every file without its own range")
    void linesOptionLimitsTheFormattedRange() throws IOException {
        var file = write("L.java", THREE_METHODS);

        assertEquals(0, run("--default-style", "--lines", "3:3", file.toString()), stderr.toString());

        assertEquals("class A {\n  void a(){int  x=1;}\n\n    void b() {\n        int y = 2;\n    }\n  void c(){int  z=3;}\n}\n",
                Files.readString(file));
    }

    @Test
    @DisplayName("--lines does not override the range written after a file name")
    void ownRangeWinsOverLinesOption() throws IOException {
        var own = write("Own.java", THREE_METHODS);
        var plain = write("Plain.java", THREE_METHODS);

        assertEquals(0, run("--default-style", "--lines", "3:3", own + ":2", plain.toString()), stderr.toString());

        var expectedForLineTwo = "class A {\n    void a() {\n        int x = 1;\n    }\n  void b(){int  y=2;}\n"
                + "  void c(){int  z=3;}\n}\n";
        assertEquals(expectedForLineTwo, Files.readString(own));
        assertTrue(Files.readString(plain).contains("    void b() {"), Files.readString(plain));
    }

    @Test
    @DisplayName("--lines needs <start:end>")
    void linesOptionRejectsAMalformedRange() throws IOException {
        var file = write("L.java", THREE_METHODS);

        assertEquals(2, run("--default-style", "--lines", "5", file.toString()));

        assertEquals("Error: --lines expects <start:end>" + NL, stderr.toString());
    }

    @Test
    @DisplayName("-s and --style load the same code style XML")
    void shortStyleOptionEqualsTheLongOne() throws IOException {
        var viaShort = write("Short.java", THREE_METHODS);
        var viaLong = write("Long.java", THREE_METHODS);

        assertEquals(0, run("-s", TABS_STYLE.toString(), "--no-editorconfig", viaShort.toString()), stderr.toString());
        CodeStyleLoader.reset();
        assertEquals(0, run("--style", TABS_STYLE.toString(), "--no-editorconfig", viaLong.toString()), stderr.toString());

        var expected = "class A {\n\tvoid a() {\n\t\tint x = 1;\n\t}\n\n\tvoid b() {\n\t\tint y = 2;\n\t}\n\n"
                + "\tvoid c() {\n\t\tint z = 3;\n\t}\n}\n";
        assertEquals(expected, Files.readString(viaShort));
        assertEquals(expected, Files.readString(viaLong));
    }

    @Test
    @DisplayName("--verbose reports the .editorconfig properties and every file it formatted")
    void verboseReportsWhatWasApplied() throws IOException {
        write(".editorconfig", "root = true\n[*.java]\nindent_size = 2\n");
        var file = write("V.java", THREE_METHODS);

        assertEquals(0, run("--verbose", file.toString()), stderr.toString());

        assertEquals(file + ": 1 .editorconfig properties, 0 ij_* keys not used by a supported language: []" + NL
                + "formatted " + file + NL, stderr.toString());
        assertEquals("", stdout.toString());
    }

    @Test
    @DisplayName("without --verbose nothing is reported on stderr")
    void quietWithoutVerbose() throws IOException {
        var file = write("Q.java", THREE_METHODS);

        assertEquals(0, run("--default-style", file.toString()), stderr.toString());

        assertEquals("", stderr.toString());
    }

    @Test
    @DisplayName("--help and -h print the help and exit 0")
    void helpIsPrinted() {
        for (var option : new String[] {"--help", "-h"}) {
            stdout.reset();

            assertEquals(0, run(option), option);

            var help = stdout.toString();
            assertTrue(help.startsWith("idea-format " + VERSION + " - IntelliJ IDEA Code Formatter" + NL), help);
            for (var documented : new String[] {"--check", "--diff", "-s, --style <path>", "--no-editorconfig",
                    "--editorconfig-for <path>", "--default-style", "--lines <start:end>", "--verbose", "--  ",
                    "-h, --help", "-v, --version", "EXIT CODES:"}) {
                assertTrue(help.contains(documented), documented + " missing in " + help);
            }
            assertEquals("", stderr.toString());
        }
    }

    @Test
    @DisplayName("--version and -v print the version and exit 0")
    void versionIsPrinted() {
        for (var option : new String[] {"--version", "-v"}) {
            stdout.reset();

            assertEquals(0, run(option), option);

            assertEquals("idea-format " + VERSION + NL, stdout.toString());
        }
    }

    @Test
    @DisplayName("no arguments print the usage on stderr and exit 2")
    void noArgumentsPrintUsage() {
        assertEquals(2, run());

        assertEquals("Usage: idea-format [options] <file[:start-end[,start-end]]>..." + NL
                + "Try 'idea-format --help' for more information." + NL, stderr.toString());
        assertEquals("", stdout.toString());
    }

    @Test
    @DisplayName("an unknown option is an error (exit 2) that names it")
    void unknownOptionIsRejected() throws IOException {
        var file = write("U.java", THREE_METHODS);

        assertEquals(2, run("--default-style", "--bogus", file.toString()));

        assertEquals("Error: unknown option --bogus" + NL, stderr.toString());
        assertEquals(THREE_METHODS, Files.readString(file));
    }

    @Test
    @DisplayName("an option that needs a value and is last on the line says so")
    void missingValueIsReported() {
        for (var option : new String[] {"--style", "-s", "--lines", "--editorconfig-for"}) {
            stderr.reset();

            assertEquals(2, run(option), option);

            assertEquals("Error: " + option + " needs a value" + NL, stderr.toString());
        }
    }

    @Test
    @DisplayName("a file type the formatter does not know is an error that names the file")
    void unsupportedFileType() throws IOException {
        var file = write("notes.txt", "text\n");

        assertEquals(2, run("--default-style", file.toString()));

        assertEquals("Error: " + file + ": unsupported file type" + NL, stderr.toString());
        assertEquals("text\n", Files.readString(file));
    }

    @Test
    @DisplayName("a file that does not exist is an error that names the file")
    void fileNotFound() {
        var missing = workDir.resolve("Missing.java");

        assertEquals(2, run("--default-style", missing.toString()));

        assertEquals("Error: " + missing + ": file not found" + NL, stderr.toString());
    }

    @Test
    @DisplayName("no file at all is an error")
    void noFiles() {
        assertEquals(2, run("--default-style"));

        assertEquals("Error: no files to format" + NL, stderr.toString());
    }

    @Test
    @DisplayName("-- ends the options: a name that looks like an option is a file, also for --help")
    void doubleDashEndsTheOptions() throws IOException {
        assertEquals(2, run("--default-style", "--", "--help"));
        // not the help text: the name was taken for a file (which has no supported extension)
        assertEquals("Error: --help: unsupported file type" + NL, stderr.toString());
        assertEquals("", stdout.toString());

        // a real file whose name starts with a dash; relative, as a user would type it
        var dashed = Path.of("-dashed-by-test.java");
        try {
            Files.writeString(dashed, THREE_METHODS);
            stderr.reset();

            assertEquals(0, run("--default-style", "--", dashed.toString()), stderr.toString());

            assertTrue(Files.readString(dashed).contains("    void b() {"), Files.readString(dashed));
        } finally {
            Files.deleteIfExists(dashed);
        }
    }

    @Test
    @DisplayName("--diff formats only the changed lines of each file in the diff")
    void diffFormatsTheChangedRanges() throws IOException {
        var first = write("First.java", THREE_METHODS);
        var second = write("Second.java", THREE_METHODS);
        var diff = "--- a/First.java\n+++ b/" + first + "\n@@ -3,0 +3,1 @@\n+  void b(){int  y=2;}\n"
                + "--- a/Second.java\n+++ b/" + second + "\n@@ -2 +2 @@\n-old\n+  void a(){int  x=1;}\n";

        assertEquals(0, runWithStdin(diff, "--default-style", "--diff"), stderr.toString());

        assertEquals("class A {\n  void a(){int  x=1;}\n\n    void b() {\n        int y = 2;\n    }\n  void c(){int  z=3;}\n}\n",
                Files.readString(first));
        assertEquals("class A {\n    void a() {\n        int x = 1;\n    }\n  void b(){int  y=2;}\n"
                + "  void c(){int  z=3;}\n}\n", Files.readString(second));
    }

    @Test
    @DisplayName("--check --diff reports only the changed lines and writes nothing")
    void checkDiffReportsTheChangedRanges() throws IOException {
        var file = write("Checked.java", THREE_METHODS);
        var diff = "--- a/Checked.java\n+++ b/" + file + "\n@@ -3,0 +3,1 @@\n+  void b(){int  y=2;}\n";

        assertEquals(1, runWithStdin(diff, "--check", "--default-style", "--diff"), stderr.toString());

        assertEquals(file + ":3: formatting differs" + NL, stdout.toString());
        assertEquals(THREE_METHODS, Files.readString(file));
    }

    @Test
    @DisplayName("--diff skips a file type the formatter does not know instead of failing")
    void diffSkipsUnsupportedFiles() throws IOException {
        var diff = "--- a/notes.txt\n+++ b/" + write("notes.txt", "x\n") + "\n@@ -1 +1 @@\n+y\n";

        assertEquals(0, runWithStdin(diff, "--check", "--default-style", "--diff"), stderr.toString());

        assertEquals("", stdout.toString());
    }
}
