package io.github.kern0x1b.ideaformat.core;

/**
 * Line separators and line numbers in source text. The IntelliJ platform works on LF only, so
 * {@link StandaloneFormatter} normalizes the text, formats it and restores the original separator.
 */
final class LineText {

    private LineText() {
    }

    /**
     * Converts a 1-based line number to a character offset (start of line).
     * Handles CRLF (\r\n), LF (\n), and CR (\r) line endings.
     */
    static int getLineStartOffset(String text, int line) {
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
    static int getLineEndOffset(String text, int line) {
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
    static String detectLineEnding(String text) {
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
    static String normalizeLineEndings(String text) {
        // Replace CRLF with LF first (order matters!)
        return text.replace("\r\n", "\n")
                   .replace("\r", "\n");
    }

    /**
     * Converts all line endings in the text to the specified line ending.
     */
    static String convertLineEndings(String text, String lineEnding) {
        if ("\n".equals(lineEnding)) {
            return text; // Already LF, no conversion needed
        }
        // First normalize to LF, then convert to target
        String normalized = normalizeLineEndings(text);
        return normalized.replace("\n", lineEnding);
    }

    /** One line of a text: its content and the separator that ends it ({@code ""} for an unterminated last line). */
    private record Line(String content, String ending) {
    }

    private static java.util.List<Line> split(String text) {
        var lines = new java.util.ArrayList<Line>();
        var start = 0;
        for (var i = 0; i < text.length(); i++) {
            var c = text.charAt(i);
            if (c == '\r' || c == '\n') {
                var end = c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n' ? i + 2 : i + 1;
                lines.add(new Line(text.substring(start, i), text.substring(i, end)));
                start = end;
                i = end - 1;
            }
        }
        if (start < text.length()) {
            lines.add(new Line(text.substring(start), ""));
        }
        return lines;
    }

    /** True when the text uses more than one kind of line separator. */
    static boolean hasMixedEndings(String text) {
        return split(text).stream().map(Line::ending).filter(ending -> !ending.isEmpty()).distinct().count() > 1;
    }

    /**
     * Gives a range-formatted text its line separators back: lines before and after the changed block keep the
     * separator they had in {@code original}; the lines of the changed block get the most common separator.
     *
     * @param formatted the formatted text, with LF separators only
     */
    static String restoreMixedEndings(String original, String formatted) {
        var before = split(original);
        var after = split(formatted);
        var limit = Math.min(before.size(), after.size());
        var head = 0;
        while (head < limit && before.get(head).content().equals(after.get(head).content())) {
            head++;
        }
        var tail = 0;
        while (tail < limit - head
                && before.get(before.size() - 1 - tail).content().equals(after.get(after.size() - 1 - tail).content())) {
            tail++;
        }
        var counts = new java.util.HashMap<String, Integer>();
        before.stream().map(Line::ending).filter(ending -> !ending.isEmpty()).forEach(ending -> counts.merge(ending, 1, Integer::sum));
        var common = counts.entrySet().stream().max(java.util.Map.Entry.<String, Integer>comparingByValue()
                .thenComparing(java.util.Map.Entry.comparingByKey())).map(java.util.Map.Entry::getKey).orElse("\n");
        var result = new StringBuilder();
        for (var i = 0; i < after.size(); i++) {
            var line = after.get(i);
            String ending;
            if (i < head) {
                ending = before.get(i).ending();
            } else if (i >= after.size() - tail) {
                ending = before.get(before.size() - (after.size() - i)).ending();
            } else {
                ending = line.ending().isEmpty() ? "" : common;
            }
            result.append(line.content()).append(ending);
        }
        return result.toString();
    }
}
