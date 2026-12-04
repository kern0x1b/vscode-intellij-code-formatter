package io.github.kern0x1b.ideaformat.config;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * A parsed {@code .editorconfig} file and the lookup of the properties it defines for a file.
 *
 * <p>Follows the EditorConfig specification: sections are matched by glob against the path relative to the
 * directory of the {@code .editorconfig}, later sections override earlier ones, keys and values are
 * case-insensitive, and {@code root = true} stops the search for parent files.</p>
 */
final class EditorConfigFile {

    private static final String FILE_NAME = ".editorconfig";

    /** Keys whose values are matched literally: the markers the formatter searches for in comments. */
    private static final java.util.Set<String> CASE_SENSITIVE_KEYS = java.util.Set.of("ij_formatter_off_tag", "ij_formatter_on_tag");

    /** Limit on the members of a {@code {n1..n2}} range and on wildcards per glob, keeping matching cheap. */
    private static final long MAX_RANGE_SIZE = 1000;
    private static final int MAX_WILDCARD_GROUPS = 6;
    private static final int MAX_GLOB_LENGTH = 256;
    /** Every {@code {a,b}} choice multiplies the ways a path can match, so a run of them backtracks exponentially. */
    private static final int MAX_BRACE_GROUPS = 8;

    private record Section(Pattern pattern, Map<String, String> properties) {
    }

    private final Path directory;
    private final boolean root;
    private final List<Section> sections;

    private EditorConfigFile(Path directory, boolean root, List<Section> sections) {
        this.directory = directory;
        this.root = root;
        this.sections = sections;
    }

    /**
     * Collects the properties that apply to {@code file}, searching {@code .editorconfig} files from the
     * file's directory upwards until one is marked {@code root = true}.
     *
     * @param file absolute path of the file to be formatted
     * @return lower-case property names mapped to lower-case values; {@code unset} values are removed
     * @throws IOException if a found {@code .editorconfig} cannot be read or has a malformed glob
     */
    static Map<String, String> propertiesFor(@NotNull Path file) throws IOException {
        var chain = new ArrayList<EditorConfigFile>();
        for (var dir = file.toAbsolutePath().normalize().getParent(); dir != null; dir = dir.getParent()) {
            var candidate = dir.resolve(FILE_NAME);
            if (Files.isRegularFile(candidate)) {
                var parsed = parse(dir, Files.readAllLines(candidate));
                chain.add(0, parsed);
                if (parsed.root) {
                    break;
                }
            }
        }
        var result = new LinkedHashMap<String, String>();
        var absoluteFile = file.toAbsolutePath().normalize();
        for (var editorConfig : chain) {
            var relative = editorConfig.directory.relativize(absoluteFile).toString().replace('\\', '/');
            for (var section : editorConfig.sections) {
                if (section.pattern.matcher(relative).matches()) {
                    section.properties.forEach((key, value) -> {
                        if ("unset".equals(value)) {
                            result.remove(key);
                        } else {
                            result.put(key, value);
                        }
                    });
                }
            }
        }
        return result;
    }

    private static EditorConfigFile parse(Path directory, List<String> lines) {
        var root = false;
        var sections = new ArrayList<Section>();
        Section current = null;
        var firstLine = true;
        for (var rawLine : lines) {
            var line = rawLine.strip();
            if (firstLine && line.startsWith("\uFEFF")) {
                line = line.substring(1).strip();
            }
            firstLine = false;
            if (line.isEmpty() || line.startsWith("#") || line.startsWith(";")) {
                continue;
            }
            if (line.startsWith("[") && line.endsWith("]")) {
                var glob = line.substring(1, line.length() - 1);
                current = new Section(globToPattern(glob), new LinkedHashMap<>());
                sections.add(current);
                continue;
            }
            var separator = line.indexOf('=');
            if (separator < 0) {
                separator = line.indexOf(':');
            }
            if (separator < 0) {
                throw new IllegalArgumentException(directory.resolve(FILE_NAME) + ": cannot parse line '" + rawLine + "'");
            }
            var key = line.substring(0, separator).strip().toLowerCase();
            var value = line.substring(separator + 1).strip();
            // Keys and the values of the standard keys are case-insensitive; the formatter tags are literal text
            if (!CASE_SENSITIVE_KEYS.contains(key)) {
                value = value.toLowerCase();
            }
            if (current == null) {
                if ("root".equals(key)) {
                    root = "true".equals(value);
                }
            } else {
                current.properties.put(key, value);
            }
        }
        return new EditorConfigFile(directory, root, sections);
    }

    /** Converts an EditorConfig section glob to a regular expression over the slash-separated relative path. */
    static Pattern globToPattern(String glob) {
        // The glob becomes a backtracking regular expression: bound its size and the number of wildcard groups
        // (a run of * counts once), or a hostile .editorconfig could hang the formatter.
        if (glob.length() > MAX_GLOB_LENGTH
                || wildcardGroups(glob) > MAX_WILDCARD_GROUPS
                || glob.chars().filter(c -> c == '{').count() > MAX_BRACE_GROUPS) {
            throw new IllegalArgumentException("Too many wildcards or {} groups in .editorconfig glob '" + glob + "'");
        }
        var anchored = glob.contains("/");
        if (glob.startsWith("/")) {
            glob = glob.substring(1);
        }
        var regex = new StringBuilder(anchored ? "" : "(?:.*/)?");
        translate(glob, regex, 0, glob.length());
        try {
            return Pattern.compile(regex.toString());
        } catch (PatternSyntaxException e) {
            throw new IllegalArgumentException("Invalid .editorconfig glob '" + glob + "'", e);
        }
    }

    /**
     * The number of wildcard groups a path can be split by at the same time: a run of {@code *} counts once, and
     * the alternatives of a {@code {a,b}} choice count as the largest alternative, not as their sum. It reads the
     * glob the way {@link #translate} does: an escaped character, a character class and an unmatched {@code {}
     * are literal text.
     */
    static int wildcardGroups(String glob) {
        return wildcardGroups(glob, 0, glob.length());
    }

    private static int wildcardGroups(String glob, int from, int to) {
        var total = 0;
        for (var i = from; i < to; i++) {
            var c = glob.charAt(i);
            if (c == '\\') {
                i++;
            } else if (c == '*') {
                total++;
                while (i + 1 < to && glob.charAt(i + 1) == '*') {
                    i++;
                }
            } else if (c == '[') {
                i = skipCharacterClass(glob, i, to);
            } else if (c == '{') {
                var close = matchingBrace(glob, i, to);
                if (close >= 0) {
                    var largest = 0;
                    for (var alternative : splitAlternatives(glob, i, close)) {
                        largest = Math.max(largest, wildcardGroups(glob, alternative[0], alternative[1]));
                    }
                    total += largest;
                    i = close;
                }
            }
        }
        return total;
    }

    private static void translate(String glob, StringBuilder out, int from, int to) {
        for (var i = from; i < to; i++) {
            var c = glob.charAt(i);
            switch (c) {
                case '*' -> {
                    var run = 1;
                    while (i + run < to && glob.charAt(i + run) == '*') {
                        run++;
                    }
                    i += run - 1;
                    out.append(run > 1 ? ".*" : "[^/]*");
                }
                case '?' -> out.append("[^/]");
                case '[' -> {
                    var close = glob.indexOf(']', i + 1);
                    if (close < 0 || close >= to) {
                        out.append("\\[");
                    } else {
                        var body = glob.substring(i + 1, close);
                        var negated = body.startsWith("!");
                        out.append('[').append(negated ? "^" : "");
                        for (var k = negated ? 1 : 0; k < body.length(); k++) {
                            var member = body.charAt(k);
                            out.append(Character.isLetterOrDigit(member) || member == '-' ? String.valueOf(member)
                                    : "\\" + member);
                        }
                        out.append(']');
                        i = close;
                    }
                }
                case '{' -> {
                    var close = matchingBrace(glob, i, to);
                    if (close < 0) {
                        out.append("\\{");
                    } else {
                        var body = glob.substring(i + 1, close);
                        var range = Pattern.compile("(-?\\d+)\\.\\.(-?\\d+)").matcher(body);
                        if (range.matches()) {
                            var low = Long.parseLong(range.group(1));
                            var high = Long.parseLong(range.group(2));
                            var first = Math.min(low, high);
                            var last = Math.max(low, high);
                            if (last - first >= MAX_RANGE_SIZE) {
                                throw new IllegalArgumentException("Numeric range {" + body + "} in .editorconfig glob '"
                                        + glob + "' has more than " + MAX_RANGE_SIZE + " members");
                            }
                            out.append("(?:");
                            for (var n = first; n <= last; n++) {
                                out.append(n == first ? "" : "|").append(n);
                            }
                            out.append(')');
                        } else {
                            out.append("(?:");
                            var alternatives = splitAlternatives(glob, i, close);
                            for (var k = 0; k < alternatives.size(); k++) {
                                out.append(k > 0 ? "|" : "");
                                translate(glob, out, alternatives.get(k)[0], alternatives.get(k)[1]);
                            }
                            out.append(')');
                        }
                        i = close;
                    }
                }
                case '\\' -> {
                    if (i + 1 < to) {
                        out.append(Pattern.quote(String.valueOf(glob.charAt(++i))));
                    }
                }
                default -> out.append(Pattern.quote(String.valueOf(c)));
            }
        }
    }

    /** The index of the {@code ]} closing the character class opened at {@code open}, or {@code open} if none. */
    private static int skipCharacterClass(String glob, int open, int limit) {
        var close = glob.indexOf(']', open + 1);
        return close >= 0 && close < limit ? close : open;
    }

    /**
     * The index of the {@code }} closing the {@code {} at {@code open}, or -1 if it is unmatched. An escaped
     * character and a character class are literal text, as in {@link #splitAlternatives}.
     */
    private static int matchingBrace(String glob, int open, int limit) {
        var depth = 0;
        for (var i = open; i < limit; i++) {
            var c = glob.charAt(i);
            if (c == '\\') {
                i++;
            } else if (c == '[') {
                i = skipCharacterClass(glob, i, limit);
            } else if (c == '{') {
                depth++;
            } else if (c == '}' && --depth == 0) {
                return i;
            }
        }
        return -1;
    }

    /**
     * The {@code [from, to)} ranges of the top-level alternatives of the {@code {a,b}} choice between {@code open}
     * and {@code close}. The single place that decides where an alternative ends, so that the wildcard count and
     * the regular expression agree: escaped characters, character classes and nested groups never split.
     */
    private static List<int[]> splitAlternatives(String glob, int open, int close) {
        var alternatives = new ArrayList<int[]>();
        var start = open + 1;
        var depth = 0;
        for (var j = open + 1; j < close; j++) {
            var c = glob.charAt(j);
            if (c == '\\') {
                j++;
            } else if (c == '[') {
                j = skipCharacterClass(glob, j, close);
            } else if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
            } else if (c == ',' && depth == 0) {
                alternatives.add(new int[] {start, j});
                start = j + 1;
            }
        }
        alternatives.add(new int[] {start, close});
        return alternatives;
    }
}
