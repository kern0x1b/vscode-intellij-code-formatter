package com.intellij.formatter.config;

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
        for (var rawLine : lines) {
            var line = rawLine.strip();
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
            var value = line.substring(separator + 1).strip().toLowerCase();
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

    private static void translate(String glob, StringBuilder out, int from, int to) {
        for (var i = from; i < to; i++) {
            var c = glob.charAt(i);
            switch (c) {
                case '*' -> {
                    if (i + 1 < to && glob.charAt(i + 1) == '*') {
                        out.append(".*");
                        i++;
                    } else {
                        out.append("[^/]*");
                    }
                }
                case '?' -> out.append("[^/]");
                case '[' -> {
                    var close = glob.indexOf(']', i + 1);
                    if (close < 0 || close >= to) {
                        out.append("\\[");
                    } else {
                        var body = glob.substring(i + 1, close);
                        out.append('[').append(body.startsWith("!") ? "^" + body.substring(1) : body).append(']');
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
                            var low = Integer.parseInt(range.group(1));
                            var high = Integer.parseInt(range.group(2));
                            out.append("(?:");
                            for (var n = Math.min(low, high); n <= Math.max(low, high); n++) {
                                out.append(n == Math.min(low, high) ? "" : "|").append(n);
                            }
                            out.append(')');
                        } else {
                            out.append("(?:");
                            var start = i + 1;
                            var depth = 0;
                            for (var j = i + 1; j < close; j++) {
                                var d = glob.charAt(j);
                                if (d == '{') {
                                    depth++;
                                } else if (d == '}') {
                                    depth--;
                                } else if (d == ',' && depth == 0) {
                                    translate(glob, out, start, j);
                                    out.append('|');
                                    start = j + 1;
                                }
                            }
                            translate(glob, out, start, close);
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

    private static int matchingBrace(String glob, int open, int limit) {
        var depth = 0;
        for (var i = open; i < limit; i++) {
            var c = glob.charAt(i);
            if (c == '\\') {
                i++;
            } else if (c == '{') {
                depth++;
            } else if (c == '}' && --depth == 0) {
                return i;
            }
        }
        return -1;
    }
}
