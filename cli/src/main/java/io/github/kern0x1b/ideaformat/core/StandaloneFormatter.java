package io.github.kern0x1b.ideaformat.core;

import io.github.kern0x1b.ideaformat.bootstrap.BootstrapLogger;
import io.github.kern0x1b.ideaformat.config.CodeStyleLoader;
import com.intellij.lang.Language;
import com.intellij.lang.LanguageParserDefinitions;
import com.intellij.openapi.command.CommandProcessor;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.editor.SmartStripTrailingSpacesFilter;
import com.intellij.openapi.editor.StripTrailingSpacesFilter;
import com.intellij.openapi.editor.StripTrailingSpacesFilterFactory;
import com.intellij.openapi.editor.impl.DocumentImpl;
import com.intellij.openapi.fileTypes.FileTypeManager;
import com.intellij.openapi.fileTypes.LanguageFileType;
import com.intellij.application.options.CodeStyle;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiDocumentManager;
import com.intellij.psi.PsiFile;
import com.intellij.psi.codeStyle.CodeStyleSettings;
import com.intellij.psi.PsiFileFactory;
import com.intellij.psi.PsiManager;
import com.intellij.psi.SingleRootFileViewProvider;
import com.intellij.psi.codeStyle.CodeStyleManager;
import com.intellij.lang.java.JavaLanguage;
import com.intellij.psi.impl.source.PsiFileImpl;
import com.intellij.psi.impl.source.codeStyle.FormatCommentsProcessor;
import com.intellij.psi.impl.source.codeStyle.PreFormatProcessor;
import org.jetbrains.kotlin.idea.KotlinLanguage;
import org.jetbrains.kotlin.idea.formatter.KotlinPreFormatProcessor;
import com.intellij.testFramework.LightVirtualFile;
import lombok.experimental.UtilityClass;
import org.jetbrains.annotations.NotNull;

import javax.swing.SwingUtilities;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;

import io.github.kern0x1b.ideaformat.bootstrap.FormatterBootstrap;

import static io.github.kern0x1b.ideaformat.bootstrap.FormatterBootstrap.getProject;
import static io.github.kern0x1b.ideaformat.bootstrap.FormatterBootstrap.initialize;
import static com.intellij.openapi.application.ApplicationManager.getApplication;

/**
 * Utility class providing standalone code formatting capabilities using IntelliJ IDEA's formatting engine.
 *
 * <p>This formatter initializes a minimal IntelliJ Platform environment and leverages
 * the native {@link CodeStyleManager} to format source code. It supports multiple
 * file types: Java, XML, HTML, JSON, YAML and Properties.</p>
 *
 * <h2>Supported File Types</h2>
 * <table>
 *     <tr><th>Language</th><th>Extensions</th></tr>
 *     <tr><td>Java</td><td>.java</td></tr>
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
 * @see io.github.kern0x1b.ideaformat.config.CodeStyleLoader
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
            var originalLineEnding = LineText.detectLineEnding(code);
            var text = LineText.normalizeLineEndings(code);

            if (ranges.isEmpty()) {
                text = formatOnce(text, fileName, null, settings);
            } else {
                // The PSI tree is rebuilt for every range, because a reformatted tree no longer matches its
                // document. Going from the last range to the first keeps the line numbers of the rest valid.
                for (var range : lastToFirst(ranges)) {
                    text = formatOnce(text, fileName, range, settings);
                }
            }
            if (!ranges.isEmpty() && LineText.hasMixedEndings(code)) {
                // lines outside the formatted ranges keep their own separators
                return LineText.restoreMixedEndings(code, text);
            }
            return LineText.convertLineEndings(text, originalLineEnding);
        } catch (FormattingException e) {
            throw e;
        } catch (Exception e) {
            BootstrapLogger.warn(COMPONENT, "Formatting failed for " + fileName, e);
            // an exception thrown on the UI thread arrives wrapped, without a message of its own
            var cause = e instanceof InvocationTargetException && e.getCause() != null ? e.getCause() : e;
            throw new FormattingException("Formatting failed: " + cause, cause);
        }
    }

    private static boolean keepsJsonTrailingCommas(CodeStyleSettings settings) {
        var effective = settings != null ? settings : CodeStyleLoader.currentSettings();
        return effective.getCustomSettings(com.intellij.json.formatter.JsonCodeStyleSettings.class).KEEP_TRAILING_COMMA;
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
        if (psiFile.getLanguage() == com.intellij.json.JsonLanguage.INSTANCE && !keepsJsonTrailingCommas(settings)) {
            // the IDE removes trailing commas before the layout pass (JsonTrailingCommaRemover)
            var withoutCommas = JsonTrailingCommas.remove(psiFile, range);
            if (!withoutCommas.equals(text)) {
                text = withoutCommas;
                psiFile = createPsiFile(PsiFileFactory.getInstance(project), fileName, text, fileType);
            }
        }
        var textRange = range == null ? null
                : new TextRange(LineText.getLineStartOffset(text, range.start()), LineText.getLineEndOffset(text, range.end()));
        if (psiFile.getLanguage().is(JavaLanguage.INSTANCE)) {
            // The IDE formats Java comments (aligned @param descriptions, one-line Javadoc) before the layout pass.
            var formatted = runPreFormat(psiFile, text, textRange, settings, project,
                    List.of(new FormatCommentsProcessor()));
            text = formatted.text();
            textRange = formatted.range();
            psiFile = createPsiFile(PsiFileFactory.getInstance(project), fileName, text, fileType);
        } else if (psiFile.getLanguage().is(KotlinLanguage.INSTANCE)) {
            // The Kotlin plugin's pre-format processors (KDoc and comments) run before its layout pass, in the order
            // of intellij.kotlin.formatter.minimal.xml.
            var formatted = runPreFormat(psiFile, text, textRange, settings, project,
                    List.of(new KotlinPreFormatProcessor(),
                            new org.jetbrains.kotlin.idea.formatter.FormatCommentsProcessor()));
            text = formatted.text();
            textRange = formatted.range();
            psiFile = createPsiFile(PsiFileFactory.getInstance(project), fileName, text, fileType);
        }
        return reformat(psiFile, textRange, settings, text);
    }

    /** The text and the range after the pre-format processors; the range is null for the whole file. */
    private record PreFormatted(String text, TextRange range) {
    }

    /**
     * Runs pre-format processors on the tree in a write action. They edit the tree directly, so the result is read
     * back as text; the layout pass then runs on a fresh PSI file, which keeps the tree and its document consistent.
     */
    private static PreFormatted runPreFormat(PsiFile psiFile, String text, TextRange textRange, CodeStyleSettings settings,
                                             Project project, List<PreFormatProcessor> processors) throws Exception {
        var commentRange = textRange != null ? textRange : new TextRange(0, text.length());
        var holder = new Object[2];
        var treeToFormat = psiFile.getNode();
        executeOnEdt(() -> runWithSettings(project, settings, () -> CommandProcessor.getInstance().executeCommand(
                project,
                () -> getApplication().runWriteAction(() -> {
                    var range = commentRange;
                    for (var processor : processors) {
                        range = processor.process(treeToFormat, range);
                    }
                    holder[0] = range;
                    holder[1] = treeToFormat.getText();
                }),
                "Format Comments",
                null
        )));
        return new PreFormatted((String) holder[1], textRange != null ? (TextRange) holder[0] : null);
    }

    /**
     * Removes the trailing spaces and tabs of the lines the range covers, as the IDE does for changed lines on save
     * (its "Changed" mode). The platform's strip filters decide which spaces stay, so raw strings keep theirs.
     * The platform's own pass ({@code DocumentImpl.stripTrailingSpaces}) covers the whole document, not a range.
     */
    private static String stripTrailingSpacesInside(Project project, Document document, int firstLine, int lastLine) {
        var filters = new ArrayList<StripTrailingSpacesFilter>();
        for (var factory : StripTrailingSpacesFilterFactory.EXTENSION_POINT.getExtensionList()) {
            var filter = factory.createFilter(project, document);
            if (filter == StripTrailingSpacesFilter.NOT_ALLOWED || filter == StripTrailingSpacesFilter.POSTPONED) {
                return document.getText();
            }
            filters.add(filter);
        }
        // split with a negative limit keeps the empty lines, so the line numbers stay those of the document
        var lines = document.getText().split("\n", -1);
        for (int line = firstLine; line <= lastLine && line < lines.length; line++) {
            int spacesToLeave = spacesToLeave(line, filters);
            if (spacesToLeave < 0) {
                continue;
            }
            var content = lines[line];
            int trailingStart = content.length();
            while (trailingStart > 0 && (content.charAt(trailingStart - 1) == ' ' || content.charAt(trailingStart - 1) == '\t')) {
                trailingStart--;
            }
            int keepUntil = Math.min(content.length(), trailingStart + spacesToLeave);
            lines[line] = content.substring(0, keepUntil);
        }
        return String.join("\n", lines);
    }

    /**
     * The number of lines a document with this text has: one more than its line feeds.
     */
    private static int countLines(String text) {
        return (int) text.chars().filter(character -> character == '\n').count() + 1;
    }

    /**
     * The same rule as the platform's strip: -1 when the line must not be touched, else how many trailing spaces stay.
     */
    private static int spacesToLeave(int line, List<StripTrailingSpacesFilter> filters) {
        for (var filter : filters) {
            if (filter instanceof SmartStripTrailingSpacesFilter smartFilter) {
                return smartFilter.getTrailingSpacesToLeave(line);
            }
            if (!filter.isStripSpacesAllowedForLine(line)) {
                return -1;
            }
        }
        return 0;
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
    private static String reformat(PsiFile psiFile, TextRange range, CodeStyleSettings settings, String textBeforeReformat)
            throws Exception {
        var project = getProject();
        var codeStyleManager = CodeStyleManager.getInstance(project);
        final Exception[] error = new Exception[1];
        // Set by the Kotlin line-range branch: after its commit the document is the result, the tree may not be.
        final String[] documentResult = new String[1];

        // Formatting must run in a write action within a command on the EDT
        executeOnEdt(() -> runWithSettings(project, settings, () -> CommandProcessor.getInstance().executeCommand(
                project,
                () -> getApplication().runWriteAction(() -> {
                    try {
                        if (range == null && psiFile.getLanguage().is(KotlinLanguage.INSTANCE)) {
                            var document = psiFile.getViewProvider().getDocument();
                            codeStyleManager.reformatText(psiFile, List.of(new TextRange(0, psiFile.getTextLength())));
                            // The IDE strips trailing spaces of changed lines (the default "Changed" mode) when it saves the document;
                            // a standalone run never saves, and the editor-based TrailingSpacesStripper needs a UI, so the document method is used.
                            ((DocumentImpl) document).stripTrailingSpaces(project, true, null);
                            PsiDocumentManager.getInstance(project).commitDocument(document);
                        } else if (range == null) {
                            codeStyleManager.reformat(psiFile);
                        } else if (psiFile.getLanguage().is(KotlinLanguage.INSTANCE)) {
                            // reformatRange edits the tree only, so the document is brought to the formatted tree before stripping.
                            var document = psiFile.getViewProvider().getDocument();
                            var documentManager = PsiDocumentManager.getInstance(project);
                            int firstLine = document.getLineNumber(range.getStartOffset());
                            int lineCountBefore = document.getLineCount();
                            codeStyleManager.reformatRange(psiFile, range.getStartOffset(), range.getEndOffset());
                            var formattedText = psiFile.getNode().getText();
                            // Only the range changes its line count, so the lines after it shift by the same amount.
                            int lastLine = document.getLineNumber(range.getEndOffset())
                                    + (countLines(formattedText) - lineCountBefore);
                            document.setText(formattedText);
                            document.setText(stripTrailingSpacesInside(project, document, firstLine, lastLine));
                            documentManager.commitDocument(document);
                            documentResult[0] = document.getText();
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
        return documentResult[0] != null ? documentResult[0] : extractText(psiFile, textBeforeReformat);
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
            if (language.isKindOf(org.jetbrains.yaml.YAMLLanguage.INSTANCE)) {
                // The YAML formatting model edits a document, so the file needs a virtual file with one behind it.
                psiFile = factory.createFileFromText(fileName, languageFileType, code, System.currentTimeMillis(), true);
            } else {
                psiFile = factory.createFileFromText(fileName, language, code);
            }

            // Method 2: If factory fails, try direct ParserDefinition approach
            // This is a fallback for languages with custom file creation logic
            if (psiFile == null) {
                var parserDef = LanguageParserDefinitions.INSTANCE.forLanguage(language);
                if (parserDef != null) {
                    // a failure here is a formatting error of this file, reported by the caller
                    var virtualFile = new LightVirtualFile(fileName, language, code);
                    var viewProvider = new SingleRootFileViewProvider(
                            PsiManager.getInstance(getProject()), virtualFile, true);
                    psiFile = parserDef.createFile(viewProvider);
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
    private static String extractText(PsiFile psiFile, String textBeforeReformat) {
        var treeText = psiFile instanceof PsiFileImpl psiFileImpl
                // calcTreeElement() returns the actual AST, ensuring fresh text
                ? psiFileImpl.calcTreeElement().getText()
                : psiFile.getText();
        if (!treeText.equals(textBeforeReformat)) {
            return treeText;
        }
        // The tree is unchanged: the engine may have written to the document instead. A document-based formatting
        // model (YAML) does, and so does the engine for any language when more than 3000 blocks change (it rewrites
        // the document at once). The IDE then syncs the tree from the document; here there is nothing that does.
        var document = psiFile.getViewProvider().getDocument();
        return document != null ? document.getText() : treeText;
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
}
