package io.github.kern0x1b.ideaformat.cli;

import io.github.kern0x1b.ideaformat.core.StandaloneFormatter.LineRange;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Reads the changed line ranges per file from a unified diff such as {@code git diff -U0}.
 */
public final class UnifiedDiffRanges {

    private static final Pattern HUNK = Pattern.compile("^@@ -\\d+(?:,(\\d+))? \\+(\\d+)(?:,(\\d+))? @@.*");

    /** {@code b/} by default; git's {@code diff.mnemonicPrefix} writes {@code w/}, {@code i/}, {@code c/} or {@code o/}. */
    private static final Pattern NEW_SIDE_PREFIX = Pattern.compile("^[bwico]/");

    private UnifiedDiffRanges() {
    }

    /**
     * @return new-side line ranges keyed by file path as written after the {@code +++ b/} prefix; deleted files and
     *         pure deletions (no new lines) are left out
     * @throws IOException if the diff cannot be read
     */
    public static Map<String, List<LineRange>> parse(BufferedReader diff) throws IOException {
        var result = new LinkedHashMap<String, List<LineRange>>();
        List<LineRange> current = null;
        var oldLeft = 0;
        var newLeft = 0;
        String line;
        while ((line = diff.readLine()) != null) {
            if (oldLeft > 0 || newLeft > 0) {
                // inside a hunk: a line such as "+++ x" is an added line "++ x", not a file header
                switch (line.isEmpty() ? ' ' : line.charAt(0)) {
                    case '-' -> oldLeft--;
                    case '+' -> newLeft--;
                    case '\\' -> { }
                    default -> {
                        oldLeft--;
                        newLeft--;
                    }
                }
                continue;
            }
            if (line.startsWith("+++ ")) {
                var path = unquote(line.substring(4).split("\t")[0]);
                if (path.equals("/dev/null")) {
                    current = null;
                } else {
                    current = result.computeIfAbsent(NEW_SIDE_PREFIX.matcher(path).replaceFirst(""),
                            key -> new ArrayList<>());
                }
                continue;
            }
            var hunk = HUNK.matcher(line);
            if (current != null && hunk.matches()) {
                var oldCount = hunk.group(1) == null ? 1 : Integer.parseInt(hunk.group(1));
                var start = Integer.parseInt(hunk.group(2));
                var count = hunk.group(3) == null ? 1 : Integer.parseInt(hunk.group(3));
                oldLeft = oldCount;
                newLeft = count;
                if (count > 0) {
                    current.add(new LineRange(start, start + count - 1));
                }
            }
        }
        return result;
    }

    /**
     * Git quotes a path with special characters in C style ({@code "b/\303\244.java"}): the escapes are
     * resolved, the octal ones as UTF-8 bytes.
     */
    static String unquote(String path) {
        if (path.length() < 2 || path.charAt(0) != '"' || path.charAt(path.length() - 1) != '"') {
            return path;
        }
        var bytes = new java.io.ByteArrayOutputStream();
        for (var i = 1; i < path.length() - 1; i++) {
            var c = path.charAt(i);
            if (c != '\\') {
                bytes.writeBytes(String.valueOf(c).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                continue;
            }
            var next = path.charAt(++i);
            if (next >= '0' && next <= '7') {
                var end = Math.min(i + 3, path.length() - 1);
                bytes.write(Integer.parseInt(path.substring(i, end), 8));
                i = end - 1;
            } else {
                bytes.write(switch (next) {
                    case 'n' -> '\n';
                    case 't' -> '\t';
                    default -> next;
                });
            }
        }
        return bytes.toString(java.nio.charset.StandardCharsets.UTF_8);
    }
}
