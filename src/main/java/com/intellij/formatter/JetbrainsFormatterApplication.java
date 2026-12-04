package com.intellij.formatter;

import com.intellij.formatter.cli.FormatterCli;

/**
 * Entry point of the command-line formatter; see {@link FormatterCli} for the behaviour.
 */
public final class JetbrainsFormatterApplication {

    /** The IntelliJ build the jar was made from, written into the manifest by the build. */
    private static final String VERSION = String.valueOf(
            JetbrainsFormatterApplication.class.getPackage().getImplementationVersion());

    private JetbrainsFormatterApplication() {
        // Application entry point - prevent instantiation
    }

    /**
     * Main entry point for the command-line formatter.
     *
     * @param args command-line arguments
     */
    public static void main(String[] args) {
        if (args.length == 0) {
            printUsage();
            System.exit(FormatterCli.EXIT_ERROR);
        }
        for (var arg : args) {
            if (arg.equals("--help") || arg.equals("-h")) {
                printHelp();
                return;
            }
            if (arg.equals("--version") || arg.equals("-v")) {
                System.out.println("idea-format " + VERSION);
                return;
            }
        }
        System.exit(new FormatterCli(System.out, System.err).run(args, FormatterCli.standardInput()));
    }

    private static void printUsage() {
        System.err.println("Usage: idea-format [options] <file[:start-end[,start-end]]>...");
        System.err.println("Try 'idea-format --help' for more information.");
    }

    private static void printHelp() {
        System.out.println("idea-format " + VERSION + " - IntelliJ IDEA Code Formatter");
        System.out.println();
        System.out.println("USAGE:");
        System.out.println("    idea-format [OPTIONS] <file[:start-end[,start-end]]>...");
        System.out.println("    git diff --relative -U0 | idea-format --check --diff");
        System.out.println();
        System.out.println("Several files are formatted in one run. A file may carry 1-based line ranges");
        System.out.println("(Foo.java:10-20,30-35); only those lines are formatted.");
        System.out.println();
        System.out.println("OPTIONS:");
        System.out.println("    --check             Format in memory, write nothing, print file:line of every");
        System.out.println("                        difference; exit 1 if there are any");
        System.out.println("    --diff              Read a unified diff (git diff -U0) from stdin and format the");
        System.out.println("                        changed lines of the files in it (unsupported types are skipped)");
        System.out.println("    -s, --style <path>  IntelliJ code style XML (Project.xml or an exported scheme)");
        System.out.println("    --no-editorconfig   Ignore .editorconfig files");
        System.out.println("    --editorconfig-for <path>  Search .editorconfig upwards from <path> instead of the file");
        System.out.println("                        (for a temporary copy of a real file; needs exactly one file)");
        System.out.println("    --default-style     Allow IntelliJ's default style when neither --style nor a");
        System.out.println("                        matching .editorconfig section is found (otherwise an error)");
        System.out.println("    --lines <start:end> Line range for every file argument without its own range");
        System.out.println("    --verbose           Report what was applied");
        System.out.println("    -h, --help          Show this help message");
        System.out.println("    -v, --version       Show version information");
        System.out.println();
        System.out.println("STYLE:");
        System.out.println("    .editorconfig is searched upwards from each file and applied over --style (or the");
        System.out.println("    defaults), including ij_* keys, as IntelliJ does.");
        System.out.println();
        System.out.println("EXIT CODES:");
        System.out.println("    0  done / nothing differs    1  --check found differences    2  error");
        System.out.println();
        System.out.println("SUPPORTED LANGUAGES:");
        System.out.println("    Java, XML, HTML, JSON, YAML, Properties");
        System.out.println();
        System.out.println("NOTES:");
        System.out.println("    - Requires Java 25 or later");
    }
}
