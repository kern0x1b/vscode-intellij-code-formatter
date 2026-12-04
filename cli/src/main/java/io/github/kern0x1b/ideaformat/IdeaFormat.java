package io.github.kern0x1b.ideaformat;

import io.github.kern0x1b.ideaformat.cli.FormatterCli;

import java.io.BufferedReader;
import java.io.PrintStream;

/**
 * Entry point of the command-line formatter; see {@link FormatterCli} for the behaviour.
 */
public final class IdeaFormat {

    /** The IntelliJ build the jar was made from, written into the manifest by the build. */
    private static final String VERSION = String.valueOf(
            IdeaFormat.class.getPackage().getImplementationVersion());

    private IdeaFormat() {
        // Application entry point - prevent instantiation
    }

    /**
     * Main entry point for the command-line formatter.
     *
     * @param args command-line arguments
     */
    public static void main(String[] args) {
        System.exit(run(args, VERSION, System.out, System.err, FormatterCli.standardInput()));
    }

    /**
     * Runs the command line: {@code --help} and {@code --version} here, everything else in {@link FormatterCli}.
     * Arguments after a {@code --} are file names, so they are never read as {@code --help} or {@code --version}.
     *
     * @param version the text printed by {@code --version} and in the help header
     * @return the process exit code
     */
    public static int run(String[] args, String version, PrintStream out, PrintStream err, BufferedReader stdin) {
        if (args.length == 0) {
            printUsage(err);
            return FormatterCli.EXIT_ERROR;
        }
        for (var arg : args) {
            if (arg.equals("--")) {
                break;
            }
            if (arg.equals("--help") || arg.equals("-h")) {
                printHelp(out, version);
                return FormatterCli.EXIT_OK;
            }
            if (arg.equals("--version") || arg.equals("-v")) {
                out.println("idea-format " + version);
                return FormatterCli.EXIT_OK;
            }
        }
        return new FormatterCli(out, err).run(args, stdin);
    }

    private static void printUsage(PrintStream err) {
        err.println("Usage: idea-format [options] <file[:start-end[,start-end]]>...");
        err.println("Try 'idea-format --help' for more information.");
    }

    private static void printHelp(PrintStream out, String version) {
        out.println("idea-format " + version + " - IntelliJ IDEA Code Formatter");
        out.println();
        out.println("USAGE:");
        out.println("    idea-format [OPTIONS] <file[:start-end[,start-end]]>...");
        out.println("    git diff --relative -U0 | idea-format --check --diff");
        out.println();
        out.println("Several files are formatted in one run. A file may carry 1-based line ranges");
        out.println("(Foo.java:10-20,30-35); only those lines are formatted.");
        out.println();
        out.println("OPTIONS:");
        out.println("    --check             Format in memory, write nothing, print file:line of every");
        out.println("                        difference; exit 1 if there are any");
        out.println("    --diff              Read a unified diff (git diff -U0) from stdin and format the");
        out.println("                        changed lines of the files in it (unsupported types are skipped)");
        out.println("    -s, --style <path>  IntelliJ code style XML (Project.xml or an exported scheme)");
        out.println("    --no-editorconfig   Ignore .editorconfig files");
        out.println("    --editorconfig-for <path>  Search .editorconfig upwards from <path> instead of the file");
        out.println("                        (for a temporary copy of a real file; needs exactly one file)");
        out.println("    --default-style     Allow IntelliJ's default style when neither --style nor a");
        out.println("                        matching .editorconfig section is found (otherwise an error)");
        out.println("    --lines <start:end> Line range for every file argument without its own range");
        out.println("    --verbose           Report what was applied");
        out.println("    --                  End of options: every following argument is a file name");
        out.println("    -h, --help          Show this help message");
        out.println("    -v, --version       Show version information");
        out.println();
        out.println("STYLE:");
        out.println("    .editorconfig is searched upwards from each file and applied over --style (or the");
        out.println("    defaults), including ij_* keys, as IntelliJ does.");
        out.println();
        out.println("EXIT CODES:");
        out.println("    0  done / nothing differs    1  --check found differences    2  error");
        out.println();
        out.println("SUPPORTED LANGUAGES:");
        out.println("    Java, XML, HTML, JSON, YAML, Properties");
        out.println();
        out.println("NOTES:");
        out.println("    - Requires Java 25 or later");
    }
}
