package io.github.kern0x1b.ideaformat.config;

import com.intellij.application.options.codeStyle.properties.AbstractCodeStylePropertyMapper;
import com.intellij.application.options.codeStyle.properties.CodeStylePropertiesUtil;
import com.intellij.application.options.codeStyle.properties.GeneralCodeStylePropertyMapper;
import com.intellij.psi.codeStyle.CodeStyleSettings;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Applies {@code .editorconfig} properties (standard keys and IntelliJ {@code ij_*} keys) to code style settings
 * through the same property mappers the IDE uses, so the key names and value parsing are IntelliJ's own.
 */
public final class EditorConfigStyle {

    /** File-wide keys and the language-level property each one sets. */
    private static final Map<String, String> FILE_WIDE_KEYS = Map.of(
            "indent_size", "indent_size",
            "tab_width", "tab_width",
            "indent_style", "indent_style",
            "max_line_length", "max_line_length",
            "ij_continuation_indent_size", "continuation_indent_size");

    private EditorConfigStyle() {
    }

    /** Result of applying the {@code .editorconfig} chain of one file. */
    public record Result(@NotNull CodeStyleSettings settings, @NotNull Map<String, String> properties,
                         @NotNull Set<String> unusedKeys) {
    }

    /**
     * Resolves the {@code .editorconfig} properties of {@code file} and applies them over a copy of {@code base}.
     *
     * @param base code style to start from; it is not modified
     * @param file absolute path of the file to be formatted
     * @return the resulting settings, the resolved properties and the {@code ij_*} keys no registered language knew
     * @throws IOException if an {@code .editorconfig} cannot be read
     */
    public static Result apply(@NotNull CodeStyleSettings base, @NotNull Path file) throws IOException {
        var properties = new java.util.LinkedHashMap<>(EditorConfigFile.propertiesFor(file));
        resolveSpecificationValues(properties);
        var settings = base.clone();
        var used = new LinkedHashSet<String>();
        // The standard keys are file-wide, so they reach the language-specific indent options too;
        // the language-specific ij_<language>_* keys applied below override them.
        CodeStylePropertiesUtil.collectMappers(settings, mapper -> {
            if (!GeneralCodeStylePropertyMapper.COMMON_DOMAIN_ID.equals(mapper.getLanguageDomainId())) {
                FILE_WIDE_KEYS.forEach((key, name) -> {
                    var value = properties.get(key);
                    if (value != null && mapper.getAccessor(name) != null) {
                        requireAccepted(mapper.getAccessor(name).setFromString(value), key, value, file);
                    }
                });
            }
        });
        CodeStylePropertiesUtil.collectMappers(settings, mapper -> {
            for (var name : mapper.enumProperties()) {
                for (var key : editorConfigKeys(mapper, name)) {
                    var value = properties.get(key);
                    if (value != null) {
                        requireAccepted(mapper.getAccessor(name).setFromString(value), key, value, file);
                        used.add(key);
                    }
                }
            }
        });
        var unused = new LinkedHashSet<String>();
        for (var key : properties.keySet()) {
            if (key.startsWith("ij_") && !used.contains(key)) {
                unused.add(key);
            }
        }
        return new Result(settings, properties, unused);
    }

    /**
     * Two values the EditorConfig specification allows are not numbers for the IDE's mappers:
     * {@code indent_size = tab} means "the tab width" and {@code max_line_length = off} means "no limit".
     */
    private static void resolveSpecificationValues(java.util.Map<String, String> properties) {
        if ("tab".equals(properties.get("indent_size"))) {
            var tabWidth = properties.get("tab_width");
            if (tabWidth != null) {
                properties.put("indent_size", tabWidth);
            } else {
                properties.remove("indent_size");
            }
        }
        if ("off".equals(properties.get("max_line_length"))) {
            properties.remove("max_line_length");
        }
    }

    /** A value the IDE cannot read is an error: formatting on with the setting ignored would hide a typo. */
    private static void requireAccepted(boolean accepted, String key, String value, Path file) {
        if (!accepted) {
            throw new IllegalArgumentException("invalid value '" + value + "' for " + key + " in the .editorconfig of " + file);
        }
    }

    /** Names under which {@code .editorconfig} can address a mapped property. */
    static List<String> editorConfigKeys(AbstractCodeStylePropertyMapper mapper, String propertyName) {
        var keys = new ArrayList<String>();
        if (GeneralCodeStylePropertyMapper.COMMON_DOMAIN_ID.equals(mapper.getLanguageDomainId())) {
            keys.add(propertyName);
            keys.add("ij_" + propertyName);
            keys.add("ij_any_" + propertyName);
        } else {
            keys.add("ij_" + mapper.getLanguageDomainId() + "_" + propertyName);
        }
        return keys;
    }
}
