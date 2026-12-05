package io.github.kern0x1b.ideaformat.bootstrap;

import lombok.experimental.UtilityClass;

import java.util.HashMap;
import java.util.Map;

import static io.github.kern0x1b.ideaformat.bootstrap.BootstrapLogger.debug;

/**
 * Initializer for IntelliJ Platform registry keys required for formatting.
 *
 * <p>The IntelliJ Platform uses a Registry as a lightweight configuration store
 * for experimental features and internal settings. Unlike application settings,
 * registry keys are meant for developer use and can be modified at runtime.</p>
 *
 * <h2>Why Registry Keys Are Needed</h2>
 * <p>Some formatting behaviors depend on registry values:</p>
 * <ul>
 *     <li>Java formatter checks compatibility flags for method chain formatting</li>
 *     <li>Kotlin formatter reads its trailing-comma default</li>
 * </ul>
 *
 * <h2>Configured Registry Keys</h2>
 * <table>
 *     <tr><th>Key</th><th>Value</th><th>Purpose</th></tr>
 *     <tr>
 *         <td>{@code java.formatter.chained.calls.pre212.compatibility}</td>
 *         <td>false</td>
 *         <td>Use new method chain formatting (post IDEA 2021.2)</td>
 *     </tr>
 *     <tr>
 *         <td>{@code kotlin.formatter.allowTrailingCommaOnCallSite}</td>
 *         <td>false</td>
 *         <td>Kotlin formatter default (declared by the Kotlin formatter module)</td>
 *     </tr>
 * </table>
 *
 * @see FormatterBootstrap
 */
@UtilityClass
public class RegistryInitializer {

    private static final String COMPONENT = "Registry";

    /**
     * Initializes the IntelliJ Platform registry with required keys.
     *
     * <p>Uses reflection because the registry class is Kotlin: its keys are set through the {@code Companion} object.
     * The key descriptor constructor changes between platform builds, so a build bump that breaks it ends the run
     * here with an error instead of formatting without the keys.</p>
     *
     * @throws IllegalStateException if the registry cannot be initialized
     */
    public static void initialize() {
        try {
            debug(COMPONENT, "Initializing registry keys");

            // Registry class was rewritten in Kotlin, access via Companion object
            var registryClass = Class.forName("com.intellij.openapi.util.registry.Registry");
            var companionField = registryClass.getDeclaredField("Companion");
            var companion = companionField.get(null);
            var companionClass = companion.getClass();

            // RegistryKeyDescriptor(name, defaultValue, description, restartRequired, overrides, pluginId, pluginDescriptorPath)
            var descriptorClass = Class.forName("com.intellij.openapi.util.registry.RegistryKeyDescriptor");
            var descriptorConstructor = descriptorClass.getConstructor(
                    String.class, String.class, String.class, boolean.class, boolean.class, String.class, String.class);

            Map<String, Object> keys = new HashMap<>();

            // Java: Use modern method chain formatting (IDEA 2021.2+)
            keys.put("java.formatter.chained.calls.pre212.compatibility",
                    descriptorConstructor.newInstance(
                            "java.formatter.chained.calls.pre212.compatibility", "false",
                            "Java formatter backward compatibility", false, false, null, null));

            // Kotlin: the default of the Kotlin formatter (kotlin-formatter-minimal, intellij.kotlin.formatter.minimal.xml)
            keys.put("kotlin.formatter.allowTrailingCommaOnCallSite",
                    descriptorConstructor.newInstance(
                            "kotlin.formatter.allowTrailingCommaOnCallSite", "false",
                            "Allow a trailing comma on call-site", false, false, null, null));

            // Register keys and mark registry as loaded
            var setContributedKeysMethod = companionClass.getMethod("setContributedKeys", Map.class);
            setContributedKeysMethod.invoke(companion, keys);

            var markAsLoadedMethod = companionClass.getMethod("markAsLoaded");
            markAsLoadedMethod.invoke(companion);

            debug(COMPONENT, "Registry initialized with " + keys.size() + " keys");
        } catch (ReflectiveOperationException | RuntimeException e) {
            throw new IllegalStateException("Cannot initialize the IntelliJ registry (did the platform build change?)", e);
        }
    }
}
