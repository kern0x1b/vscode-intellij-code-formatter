package com.intellij.formatter.core;

import com.intellij.formatter.bootstrap.BootstrapLogger;
import com.intellij.formatter.config.CodeStyleLoader;
import com.intellij.lang.Language;
import com.intellij.lang.LanguageParserDefinitions;
import com.intellij.openapi.command.CommandProcessor;
import com.intellij.openapi.fileTypes.FileTypeManager;
import com.intellij.openapi.fileTypes.LanguageFileType;
import com.intellij.application.options.CodeStyle;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiFile;
import com.intellij.psi.codeStyle.CodeStyleSettings;
import com.intellij.psi.PsiFileFactory;
import com.intellij.psi.PsiManager;
import com.intellij.psi.SingleRootFileViewProvider;
import com.intellij.psi.codeStyle.CodeStyleManager;
import com.intellij.psi.impl.source.PsiFileImpl;
import com.intellij.testFramework.LightVirtualFile;
import lombok.experimental.UtilityClass;
import org.jetbrains.annotations.NotNull;

import javax.swing.SwingUtilities;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;

import com.intellij.formatter.bootstrap.FormatterBootstrap;

import static com.intellij.formatter.bootstrap.FormatterBootstrap.getProject;
import static com.intellij.formatter.bootstrap.FormatterBootstrap.initialize;
import static com.intellij.openapi.application.ApplicationManager.getApplication;

/**
 * Utility class providing standalone code formatting capabilities using IntelliJ IDEA's formatting engine.
 *
 * <p>This formatter initializes a minimal IntelliJ Platform environment and leverages
 * the native {@link CodeStyleManager} to format source code. It supports multiple
 * file types including Java, XML, JSON, YAML, Groovy, Kotlin, and Properties.</p>
 *
 * <h2>Supported File Types</h2>
 * <table>
 *     <tr><th>Language</th><th>Extensions</th></tr>
 *     <tr><td>Java</td><td>.java</td></tr>
 *     <tr><td>Kotlin</td><td>.kt, .kts, .gradle.kts</td></tr>
 *     <tr><td>Groovy</td><td>.groovy, .gradle</td></tr>
 *     <tr><td>XML</td><td>.xml, .xsd, .xsl, .xslt, .wsdl, .fxml, .pom</td></tr>
 *     <tr><td>HTML</td><td>.html, .htm, .xhtml</td></tr>
 *     <tr><td>JSON</td><td>.json</td></tr>
 *     <tr><td>YAML</td><td>.yaml, .yml</td></tr>
 *     <tr><td>Properties</td><td>.properties</td></tr>
 * </table>
 *
 * <h2>Example Usage</h2>
 * <pre>{@code
 * // Format entire file
 * String javaCode = "public class Test{void method(){}}";
 * String formatted = StandaloneFormatter.formatCode(javaCode, "Test.java");
 *
 * // Format specific line range (1-based)
 * String rangeFormatted = StandaloneFormatter.formatCodeRange(javaCode, "Test.java", 1, 5);
 *
 * // Format XML
 * String xml = "<root><child>text</child></root>";
 * String formattedXml = StandaloneFormatter.formatCode(xml, "config.xml");
 * }</pre>
 *
 * <h2>Custom Code Styles</h2>
 * <p>Load custom IntelliJ code style settings before formatting:</p>
 * <pre>{@code
 * CodeStyleLoader.loadFromFile("/path/to/code-style.xml");
 * String formatted = StandaloneFormatter.formatCode(code, "MyClass.java");
 * }</pre>
 *
 * @see com.intellij.formatter.config.CodeStyleLoader
 * @see FormattingException
 */
@UtilityClass
public class StandaloneFormatter {

    private static final String COMPONENT = "Formatter";

    /** A 1-based, inclusive range of lines. */
    public record LineRange(int start, int end) {
        public LineRange {
            if (start < 1 || end < start) {
                throw new IllegalArgumentException("Invalid line range " + start + "-" + end);
            }
        }
    }

    /**
     * Formats the given source code with the code style currently loaded into the project.
     *
     * @param code     the source code to format
     * @param fileName the filename used to detect file type (e.g., "MyClass.java")
     * @return the formatted source code
     * @throws FormattingException if formatting fails due to parsing errors or unsupported file type
     */
    public static String formatCode(@NotNull String code, @NotNull String fileName) throws FormattingException {
        return formatText(code, fileName, List.of(), null);
    }

    /**
     * Formats a line range with the code style currently loaded into the project; everything outside the
     * range is left untouched.
     *
     * @param startLine the starting line number (1-based, inclusive)
     * @param endLine   the ending line number (1-based, inclusive)
     * @throws FormattingException if formatting fails due to parsing errors or invalid line range
     */
    public static String formatCodeRange(@NotNull String code,
                                         @NotNull String fileName,
                                         int startLine,
                                         int endLine) throws FormattingException {
        return formatText(code, fileName, List.of(new LineRange(startLine, endLine)), null);
    }

    /**
     * Formats the code with explicitly given settings, e.g. the project style overlaid with {@code .editorconfig}.
     *
     * @param ranges line ranges to format; empty formats the whole file
     * @throws FormattingException if formatting fails
     */
    public static String format(@NotNull String code,
                                @NotNull String fileName,
                                @NotNull List<LineRange> ranges,
                                @NotNull CodeStyleSettings settings) throws FormattingException {
        return formatText(code, fileName, ranges, settings);
    }

    private static String formatText(String code, String fileName, List<LineRange> ranges,
                                    CodeStyleSettings settings) throws FormattingException {
        initialize();
        FormatterBootstrap.ensureLanguageRegistered(fileName);

        BootstrapLogger.debug(COMPONENT, "Formatting: " + fileName + " " + ranges);

        try {
            var originalLineEnding = detectLineEnding(code);
            var text = normalizeLineEndings(code);

            if (ranges.isEmpty()) {
                text = formatOnce(text, fileName, null, settings);
            } else {
                // The PSI tree is rebuilt for every range, because a reformatted tree no longer matches its
                // document. Going from the last range to the first keeps the line numbers of the rest valid.
                for (var range : lastToFirst(ranges)) {
                    text = formatOnce(text, fileName, range, settings);
                }
            }
            return convertLineEndings(text, originalLineEnding);
        } catch (FormattingException e) {
            throw e;
        } catch (Exception e) {
            BootstrapLogger.warn(COMPONENT, "Formatting failed for " + fileName, e);
            throw new FormattingException("Formatting failed: " + e.getMessage(), e);
        }
    }

    /** Formats the whole text ({@code range == null}) or one line range of it, in a fresh PSI file. */
    private static String formatOnce(String text, String fileName, LineRange range, CodeStyleSettings settings)
            throws Exception {
        var project = getProject();
        var fileType = FileTypeManager.getInstance().getFileTypeByFileName(fileName);
        var psiFile = createPsiFile(PsiFileFactory.getInstance(project), fileName, text, fileType);
        if (psiFile == null) {
            throw new FormattingException("Failed to create PsiFile for: " + fileName +
                    ". The file type may not be supported.");
        }
        var textRange = range == null ? null
                : new TextRange(getLineStartOffset(text, range.start()), getLineEndOffset(text, range.end()));
        return extractText(reformat(psiFile, textRange, settings));
    }

    /** Sorts the ranges, merges overlapping or touching ones and returns them last first. */
    private static List<LineRange> lastToFirst(List<LineRange> ranges) {
        var sorted = new ArrayList<>(ranges);
        sorted.sort(java.util.Comparator.comparingInt(LineRange::start));
        var merged = new ArrayList<LineRange>();
        for (var range : sorted) {
            if (!merged.isEmpty() && range.start() <= merged.getLast().end() + 1) {
                var last = merged.removeLast();
                merged.add(new LineRange(last.start(), Math.max(last.end(), range.end())));
            } else {
                merged.add(range);
            }
        }
        java.util.Collections.reverse(merged);
        return merged;
    }

    /**
     * Reformats the whole file ({@code range == null}) or one range. The PSI file has no document behind it,
     * so the PSI-based {@code reformat}/{@code reformatRange} are used ({@code reformatText} needs a document).
     */
    private static PsiFile reformat(PsiFile psiFile, TextRange range, CodeStyleSettings settings) throws Exception {
        var project = getProject();
        var codeStyleManager = CodeStyleManager.getInstance(project);
        final Exception[] error = new Exception[1];

        // Formatting must run in a write action within a command on the EDT
        executeOnEdt(() -> runWithSettings(project, settings, () -> CommandProcessor.getInstance().executeCommand(
                project,
                () -> getApplication().runWriteAction(() -> {
                    try {
                        if (range == null) {
                            codeStyleManager.reformat(psiFile);
                        } else {
                            codeStyleManager.reformatRange(psiFile, range.getStartOffset(), range.getEndOffset());
                        }
                    } catch (Exception e) {
                        error[0] = e;
                    }
                }),
                "Format Code",
                null
        )));

        if (error[0] != null) {
            throw error[0];
        }
        return psiFile;
    }

    /**
     * Creates a PsiFile from source code with automatic language detection.
     */
    private static PsiFile createPsiFile(PsiFileFactory factory, String fileName, String code, Object fileType) {
        PsiFile psiFile = null;

        // Try Language-based creation first (more reliable for language plugins)
        if (fileType instanceof LanguageFileType languageFileType) {
            Language language = languageFileType.getLanguage();

            // Method 1: Use PsiFileFactory with Language
            psiFile = factory.createFileFromText(fileName, language, code);

            // Method 2: If factory fails, try direct ParserDefinition approach
            // This is a fallback for languages with custom file creation logic
            if (psiFile == null) {
                var parserDef = LanguageParserDefinitions.INSTANCE.forLanguage(language);
                if (parserDef != null) {
                    try {
                        var virtualFile = new LightVirtualFile(fileName, language, code);
                        var viewProvider = new SingleRootFileViewProvider(
                                PsiManager.getInstance(getProject()), virtualFile, true);
                        psiFile = parserDef.createFile(viewProvider);
                    } catch (Exception e) {
                        BootstrapLogger.skipped(COMPONENT, "ParserDefinition file creation",
                                e.getClass().getSimpleName());
                    }
                }
            }
        }

        // Fallback to FileType-based creation
        if (psiFile == null) {
            psiFile = factory.createFileFromText(fileName, (com.intellij.openapi.fileTypes.FileType) fileType, code);
        }

        return psiFile;
    }

    /**
     * Extracts text from a PsiFile.
     *
     * <p>For PsiFileImpl, we use calcTreeElement() to get the AST and extract text
     * from it. This ensures we get the latest formatted text, not a cached version.</p>
     */
    private static String extractText(PsiFile psiFile) {
        if (psiFile instanceof PsiFileImpl psiFileImpl) {
            // calcTreeElement() returns the actual AST, ensuring fresh text
            return psiFileImpl.calcTreeElement().getText();
        }
        return psiFile.getText();
    }

    /** Runs the task with the given settings in force on the current thread; they are thread-local. */
    private static void runWithSettings(Project project, CodeStyleSettings settings, Runnable task) {
        CodeStyle.runWithLocalSettings(project, settings != null ? settings : CodeStyleLoader.currentSettings(), task);
    }

    /**
     * Executes a task on the Event Dispatch Thread (EDT), where the platform requires write actions.
     */
    private static void executeOnEdt(Runnable task) throws InvocationTargetException, InterruptedException {
        if (SwingUtilities.isEventDispatchThread()) {
            task.run();
        } else {
            SwingUtilities.invokeAndWait(task);
        }
    }

    /**
     * Converts a 1-based line number to a character offset (start of line).
     * Handles CRLF (\r\n), LF (\n), and CR (\r) line endings.
     */
    private static int getLineStartOffset(String text, int line) {
        var currentLine = 1;
        var offset = 0;

        while (currentLine < line && offset < text.length()) {
            char c = text.charAt(offset);
            if (c == '\r') {
                // Check if it's CRLF
                if (offset + 1 < text.length() && text.charAt(offset + 1) == '\n') {
                    offset++; // Skip the \n as well
                }
                currentLine++;
            } else if (c == '\n') {
                currentLine++;
            }
            offset++;
        }
        return offset;
    }

    /**
     * Converts a 1-based line number to a character offset (end of line).
     * Handles CRLF (\r\n), LF (\n), and CR (\r) line endings.
     */
    private static int getLineEndOffset(String text, int line) {
        var currentLine = 1;
        var offset = 0;

        while (offset < text.length()) {
            char c = text.charAt(offset);
            if (c == '\r') {
                if (currentLine == line) {
                    return offset;
                }
                // Check if it's CRLF
                if (offset + 1 < text.length() && text.charAt(offset + 1) == '\n') {
                    offset++; // Skip the \n as well
                }
                currentLine++;
            } else if (c == '\n') {
                if (currentLine == line) {
                    return offset;
                }
                currentLine++;
            }
            offset++;
        }
        return text.length();
    }

    /**
     * Detects the line ending style used in the text.
     * Returns CRLF (\r\n), LF (\n), CR (\r), or the system default if none found.
     */
    private static String detectLineEnding(String text) {
        if (text.contains("\r\n")) {
            return "\r\n"; // CRLF (Windows)
        }
        if (text.contains("\n")) {
            return "\n"; // LF (Unix/Linux/macOS)
        }
        if (text.contains("\r")) {
            return "\r"; // CR (old Mac, rare)
        }
        return System.lineSeparator(); // Default to system line separator
    }

    /**
     * Normalizes all line endings in the text to LF (\n).
     * IntelliJ Platform expects LF line endings internally.
     */
    private static String normalizeLineEndings(String text) {
        // Replace CRLF with LF first (order matters!)
        return text.replace("\r\n", "\n")
                   .replace("\r", "\n");
    }

    /**
     * Converts all line endings in the text to the specified line ending.
     */
    private static String convertLineEndings(String text, String lineEnding) {
        if ("\n".equals(lineEnding)) {
            return text; // Already LF, no conversion needed
        }
        // First normalize to LF, then convert to target
        String normalized = normalizeLineEndings(text);
        return normalized.replace("\n", lineEnding);
    }
}
