package io.github.kern0x1b.ideaformat.core;

import com.intellij.json.JsonElementTypes;
import com.intellij.json.psi.JsonArray;
import com.intellij.json.psi.JsonObject;
import com.intellij.json.psi.impl.JsonRecursiveElementVisitor;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiComment;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiErrorElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiWhiteSpace;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Removes the trailing commas of JSON objects and arrays, as the IDE's {@code JsonTrailingCommaRemover} does when
 * {@code ij_json_keep_trailing_comma} is false. The IDE edits a document; this works on the text, because the
 * formatter has no document, so it is the same rule applied before the layout pass.
 */
final class JsonTrailingCommas {

    private JsonTrailingCommas() {
    }

    /**
     * @param lines the 1-based lines being formatted; commas on other lines stay ({@code null}: every line)
     * @return the text of {@code file} without the commas that stand between the last value and the closing bracket
     */
    static @NotNull String remove(@NotNull PsiFile file, @Nullable StandaloneFormatter.LineRange lines) {
        var commas = new ArrayList<TextRange>();
        file.accept(new JsonRecursiveElementVisitor() {
            @Override
            public void visitArray(@NotNull JsonArray array) {
                super.visitArray(array);
                var last = array.getLastChild();
                if (last != null && last.getNode().getElementType() == JsonElementTypes.R_BRACKET) {
                    var values = array.getValueList();
                    collectCommas(values.isEmpty() ? array.getFirstChild() : values.get(values.size() - 1), commas);
                }
            }

            @Override
            public void visitObject(@NotNull JsonObject object) {
                super.visitObject(object);
                var last = object.getLastChild();
                if (last != null && last.getNode().getElementType() == JsonElementTypes.R_CURLY) {
                    var properties = object.getPropertyList();
                    collectCommas(properties.isEmpty() ? object.getFirstChild() : properties.get(properties.size() - 1), commas);
                }
            }
        });
        var text = new StringBuilder(file.getText());
        if (lines != null) {
            var original = file.getText();
            commas.removeIf(comma -> {
                var line = 1 + (int) original.substring(0, comma.getStartOffset()).chars().filter(c -> c == '\n').count();
                return line < lines.start() || line > lines.end();
            });
        }
        commas.sort(Comparator.comparingInt(TextRange::getStartOffset).reversed());
        for (var comma : commas) {
            text.delete(comma.getStartOffset(), comma.getEndOffset());
        }
        return text.toString();
    }

    private static void collectCommas(@Nullable PsiElement lastValueOrOpeningBracket, List<TextRange> commas) {
        if (lastValueOrOpeningBracket == null) {
            return;
        }
        for (var element = lastValueOrOpeningBracket.getNextSibling(); element != null; element = element.getNextSibling()) {
            var isComma = element.getNode().getElementType() == JsonElementTypes.COMMA
                    || element instanceof PsiErrorElement && ",".equals(element.getText());
            if (isComma) {
                commas.add(element.getTextRange());
            } else if (!(element instanceof PsiComment) && !(element instanceof PsiWhiteSpace)) {
                break;
            }
        }
    }
}
