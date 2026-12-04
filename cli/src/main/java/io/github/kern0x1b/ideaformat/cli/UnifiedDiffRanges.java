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

    private static final Pattern HUNK = Pattern.compile("^@@ -\\d+(?:,\\d+)? \\+(\\d+)(?:,(\\d+))? @@.*");

    private UnifiedDiffRanges() {
    }

    /**
     * @return new-side line ranges keyed by file path as written after {@code +++ b/}; deleted files and
     *         pure deletions (no new lines) are left out
     * @throws IOException if the diff cannot be read
     */
    public static Map<String, List<LineRange>> parse(BufferedReader diff) throws IOException {
        var result = new LinkedHashMap<String, List<LineRange>>();
        List<LineRange> current = null;
        String line;
        while ((line = diff.readLine()) != null) {
            if (line.startsWith("+++ ")) {
                var path = line.substring(4).split("\t")[0];
                if (path.equals("/dev/null")) {
                    current = null;
                } else {
                    current = result.computeIfAbsent(path.startsWith("b/") ? path.substring(2) : path,
                            key -> new ArrayList<>());
                }
                continue;
            }
            var hunk = HUNK.matcher(line);
            if (current != null && hunk.matches()) {
                var start = Integer.parseInt(hunk.group(1));
                var count = hunk.group(2) == null ? 1 : Integer.parseInt(hunk.group(2));
                if (count > 0) {
                    current.add(new LineRange(start, start + count - 1));
                }
            }
        }
        return result;
    }
}
