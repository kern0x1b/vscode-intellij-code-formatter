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
}
