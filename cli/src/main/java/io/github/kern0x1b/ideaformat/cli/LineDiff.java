package io.github.kern0x1b.ideaformat.cli;

import java.util.ArrayList;
import java.util.List;

/**
 * Line-based difference between two texts, reported as hunks over the first text.
 */
public final class LineDiff {

    /** Above this many cells the exact diff is replaced by one hunk spanning the differing middle part. */
    private static final long MAX_CELLS = 25_000_000L;

    /**
     * A changed region.
     *
     * @param originalStart 1-based first line of the region in the original text; for a pure insertion
     *                      the line before which the new lines would appear
     * @param originalCount number of original lines in the region (0 for a pure insertion)
     * @param formattedCount number of lines that replace them
     */
    public record Hunk(int originalStart, int originalCount, int formattedCount) {
    }

    private LineDiff() {
    }

    /** Returns the hunks that turn {@code original} into {@code formatted}; empty if the texts are equal. */
    public static List<Hunk> hunks(String original, String formatted) {
        var a = original.split("\n", -1);
        var b = formatted.split("\n", -1);
        var prefix = 0;
        while (prefix < a.length && prefix < b.length && a[prefix].equals(b[prefix])) {
            prefix++;
        }
        var suffix = 0;
        while (suffix < a.length - prefix && suffix < b.length - prefix
                && a[a.length - 1 - suffix].equals(b[b.length - 1 - suffix])) {
            suffix++;
        }
        var n = a.length - prefix - suffix;
        var m = b.length - prefix - suffix;
        var hunks = new ArrayList<Hunk>();
        if (n == 0 && m == 0) {
            return hunks;
        }
        if ((long) n * m > MAX_CELLS) {
            hunks.add(new Hunk(prefix + 1, n, m));
            return hunks;
        }
        var lcs = new int[n + 1][m + 1];
        for (var i = n - 1; i >= 0; i--) {
            for (var j = m - 1; j >= 0; j--) {
                lcs[i][j] = a[prefix + i].equals(b[prefix + j]) ? lcs[i + 1][j + 1] + 1
                        : Math.max(lcs[i + 1][j], lcs[i][j + 1]);
            }
        }
        var i = 0;
        var j = 0;
        while (i < n || j < m) {
            if (i < n && j < m && a[prefix + i].equals(b[prefix + j])) {
                i++;
                j++;
                continue;
            }
            var startI = i;
            var startJ = j;
            while ((i < n || j < m) && !(i < n && j < m && a[prefix + i].equals(b[prefix + j]))) {
                if (j >= m || (i < n && lcs[i + 1][j] >= lcs[i][j + 1])) {
                    i++;
                } else {
                    j++;
                }
            }
            hunks.add(new Hunk(prefix + startI + 1, i - startI, j - startJ));
        }
        return hunks;
    }
}
