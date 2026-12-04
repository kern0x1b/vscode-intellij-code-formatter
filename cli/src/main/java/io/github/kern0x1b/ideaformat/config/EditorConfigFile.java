package io.github.kern0x1b.ideaformat.config;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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

    private record Section(Glob glob, Map<String, String> properties) {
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
                if (section.glob.matches(relative)) {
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
                current = new Section(Glob.compile(glob), new LinkedHashMap<>());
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
}
