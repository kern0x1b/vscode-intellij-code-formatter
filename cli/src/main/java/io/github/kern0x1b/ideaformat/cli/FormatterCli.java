package io.github.kern0x1b.ideaformat.cli;

import io.github.kern0x1b.ideaformat.bootstrap.FormatterBootstrap;
import io.github.kern0x1b.ideaformat.bootstrap.LanguageExtensionsRegistrar;
import io.github.kern0x1b.ideaformat.config.CodeStyleLoader;
import io.github.kern0x1b.ideaformat.config.EditorConfigStyle;
import io.github.kern0x1b.ideaformat.core.CodeStyleLoadException;
import io.github.kern0x1b.ideaformat.core.FormattingException;
import io.github.kern0x1b.ideaformat.core.StandaloneFormatter;
import io.github.kern0x1b.ideaformat.core.StandaloneFormatter.LineRange;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Command line driver: formats several files in one JVM, optionally restricted to line ranges per file,
 * either writing the result or only checking it.
 */
public final class FormatterCli {

    /** Everything is formatted or already formatted. */
    public static final int EXIT_OK = 0;
    /** {@code --check} found files that would change. */
    public static final int EXIT_DIFFERENCES = 1;
    /** Bad usage, missing style, or a file that could not be formatted. */
    public static final int EXIT_ERROR = 2;

    private static final Pattern RANGE_SUFFIX = Pattern.compile("(.*):(\\d+(?:-\\d+)?(?:,\\d+(?:-\\d+)?)*)");

    private final PrintStream out;
    private final PrintStream err;

    private boolean check;
    private boolean allowDefaultStyle;
    private boolean useEditorConfig = true;
    private boolean verbose;
    private boolean diffFromStdin;
    private String stylePath;
    private Path editorConfigLookupFile;
    private LineRange defaultRange;
    private final Map<Path, List<LineRange>> targets = new LinkedHashMap<>();
    private final List<Path> explicitFiles = new ArrayList<>();

    public FormatterCli(PrintStream out, PrintStream err) {
        this.out = out;
        this.err = err;
    }

    /**
     * Runs the formatter.
     *
     * @param args command line arguments
     * @param stdin source of the unified diff for {@code --diff}
     * @return process exit code
     */
    public int run(String[] args, BufferedReader stdin) {
        try {
            parseArguments(args, stdin);
        } catch (IllegalArgumentException | IOException e) {
            err.println("Error: " + e.getMessage());
            return EXIT_ERROR;
        }
        if (targets.isEmpty()) {
            if (diffFromStdin) {
                return EXIT_OK; // a diff without added or changed lines of a supported file has nothing to format
            }
            err.println("Error: no files to format");
            return EXIT_ERROR;
        }
        try {
            FormatterBootstrap.initialize();
            // Language-specific settings classes exist only once the language is registered,
            // so the style XML must be read after that.
            for (var file : targets.keySet()) {
                FormatterBootstrap.ensureLanguageRegistered(file.getFileName().toString());
            }
            if (stylePath != null) {
                CodeStyleLoader.loadFromFile(stylePath);
            }
        } catch (CodeStyleLoadException e) {
            err.println("Error: cannot load code style " + stylePath + ": " + e.getMessage());
            return EXIT_ERROR;
        } catch (RuntimeException | LinkageError e) {
            // a platform step that cannot be set up (after a bump of the IntelliJ build, for example) is an error
            // (exit 2) and never "--check found differences" (exit 1), which an uncaught exception would give
            err.println("Error: cannot start the formatter: " + e.getMessage()
                    + (e.getCause() != null ? " (" + e.getCause() + ")" : ""));
            if (Boolean.getBoolean("formatter.debug")) {
                e.printStackTrace(err);
            }
            return EXIT_ERROR;
        }

        var failed = false;
        var differences = false;
        for (var target : targets.entrySet()) {
            try {
                differences |= process(target.getKey(), target.getValue());
            } catch (CodeStyleLoadException | FormattingException | IOException | IllegalArgumentException e) {
                err.println(target.getKey() + ": " + e.getMessage());
                failed = true;
            } catch (RuntimeException | LinkageError | StackOverflowError | OutOfMemoryError e) {
                // an unexpected failure is an error (exit 2), never "--check found differences" (exit 1)
                err.println(target.getKey() + ": " + e.getClass().getSimpleName() + ": " + e.getMessage());
                failed = true;
            }
        }
        if (failed) {
            return EXIT_ERROR;
        }
        return check && differences ? EXIT_DIFFERENCES : EXIT_OK;
    }

    private boolean process(Path file, List<LineRange> ranges)
            throws CodeStyleLoadException, FormattingException, IOException {
        var fileName = file.getFileName().toString();
        FormatterBootstrap.ensureLanguageRegistered(fileName);
        var settings = CodeStyleLoader.currentSettings();
        var insertFinalNewline = false;
        if (useEditorConfig) {
            var styled = EditorConfigStyle.apply(settings, (editorConfigLookupFile != null ? editorConfigLookupFile : file).toAbsolutePath());
            if (styled.properties().isEmpty() && !CodeStyleLoader.isLoaded() && !allowDefaultStyle) {
                throw new CodeStyleLoadException("no code style: no .editorconfig section matches this file and "
                        + "no --style was given (pass --default-style to use IntelliJ's defaults)");
            }
            settings = styled.settings();
            insertFinalNewline = "true".equals(styled.properties().get("insert_final_newline"));
            if (verbose) {
                err.println(file + ": " + styled.properties().size() + " .editorconfig properties, "
                        + styled.unusedKeys().size() + " ij_* keys not used by a supported language: "
                        + styled.unusedKeys());
            }
        } else if (!CodeStyleLoader.isLoaded() && !allowDefaultStyle) {
            throw new CodeStyleLoadException("no code style: pass --style or enable .editorconfig "
                    + "(or --default-style to use IntelliJ's defaults)");
        }

        String text;
        try {
            text = Files.readString(file, StandardCharsets.UTF_8);
        } catch (java.nio.charset.CharacterCodingException e) {
            throw new IOException("not valid UTF-8", e);
        }
        // A byte order mark is not part of the code: format without it and put it back
        var byteOrderMark = text.startsWith("\uFEFF") ? "\uFEFF" : "";
        var original = text.substring(byteOrderMark.length());
        var formatted = StandaloneFormatter.format(original, fileName, ranges, settings);
        if (formatted.equals(original)) {
            return false;
        }
        if (insertFinalNewline && ranges.isEmpty() && !formatted.endsWith("\n") && !formatted.endsWith("\r")) {
            // insert_final_newline = true: the IDE saves a file it changed with a final line break
            // (a file the formatter leaves alone is not saved, so it keeps its ending)
            formatted += formatted.contains("\r\n") ? "\r\n" : "\n";
        }
        if (check) {
            var normalizedOriginal = original.replace("\r\n", "\n").replace('\r', '\n');
            var normalizedFormatted = formatted.replace("\r\n", "\n").replace('\r', '\n');
            var hunks = LineDiff.hunks(normalizedOriginal, normalizedFormatted);
            if (hunks.isEmpty()) {
                out.println(file + ":1: line separators differ");
            }
            for (var hunk : hunks) {
                out.println(file + ":" + hunk.originalStart() + ": formatting differs");
            }
            return true;
        }
        Files.writeString(file, byteOrderMark + formatted, StandardCharsets.UTF_8);
        if (verbose) {
            err.println("formatted " + file);
        }
        return true;
    }

    private void parseArguments(String[] args, BufferedReader stdin) throws IOException {
        var optionsEnded = false;
        for (var i = 0; i < args.length; i++) {
            var arg = args[i];
            if (optionsEnded) {
                addFileArgument(arg);
                continue;
            }
            switch (arg) {
                case "--" -> optionsEnded = true;
                case "--check" -> check = true;
                case "--default-style" -> allowDefaultStyle = true;
                case "--no-editorconfig" -> useEditorConfig = false;
                case "--verbose" -> verbose = true;
                case "--diff" -> diffFromStdin = true;
                case "--style", "-s" -> stylePath = requireValue(args, ++i, arg);
                case "--editorconfig-for" -> editorConfigLookupFile = Path.of(requireValue(args, ++i, arg));
                case "--lines" -> {
                    var parts = requireValue(args, ++i, arg).split(":");
                    if (parts.length != 2) {
                        throw new IllegalArgumentException("--lines expects <start:end>");
                    }
                    defaultRange = new LineRange(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]));
                }
                default -> {
                    if (arg.startsWith("-")) {
                        throw new IllegalArgumentException("unknown option " + arg);
                    }
                    addFileArgument(arg);
                }
            }
        }
        for (var file : explicitFiles) {
            // a file named without a range is formatted completely, even when it is also named with a range
            targets.put(file, defaultRange == null ? List.of() : List.of(defaultRange));
        }
        if (diffFromStdin) {
            for (var entry : UnifiedDiffRanges.parse(stdin).entrySet()) {
                var file = Path.of(entry.getKey());
                if (!entry.getValue().isEmpty() && LanguageExtensionsRegistrar.getLanguageGroupForFile(file.getFileName().toString()) != null) {
                    targets.merge(file, entry.getValue(), (left, right) -> {
                        if (left.isEmpty()) {
                            return left; // already the whole file
                        }
                        var merged = new ArrayList<>(left);
                        merged.addAll(right);
                        return merged;
                    });
                }
            }
        }
        if (editorConfigLookupFile != null && targets.size() != 1) {
            throw new IllegalArgumentException("--editorconfig-for needs exactly one file to format");
        }
        for (var file : targets.keySet()) {
            if (LanguageExtensionsRegistrar.getLanguageGroupForFile(file.getFileName().toString()) == null) {
                throw new IllegalArgumentException(file + ": unsupported file type");
            }
            if (!Files.isRegularFile(file)) {
                throw new IllegalArgumentException(file + ": file not found");
            }
        }
    }

    private void addFileArgument(String arg) {
        var rangeSuffix = RANGE_SUFFIX.matcher(arg);
        if (!rangeSuffix.matches()) {
            explicitFiles.add(Path.of(arg));
            return;
        }
        var ranges = new ArrayList<LineRange>();
        for (var part : rangeSuffix.group(2).split(",")) {
            var bounds = part.split("-");
            var start = Integer.parseInt(bounds[0]);
            ranges.add(new LineRange(start, bounds.length > 1 ? Integer.parseInt(bounds[1]) : start));
        }
        targets.merge(Path.of(rangeSuffix.group(1)), ranges, (left, right) -> {
            var merged = new ArrayList<>(left);
            merged.addAll(right);
            return merged;
        });
    }

    private static String requireValue(String[] args, int index, String option) {
        if (index >= args.length) {
            throw new IllegalArgumentException(option + " needs a value");
        }
        return args[index];
    }

    /** Reads stdin only when {@code --diff} is used. */
    public static BufferedReader standardInput() {
        return new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
    }
}
