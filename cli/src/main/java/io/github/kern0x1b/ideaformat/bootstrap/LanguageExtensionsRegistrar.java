package io.github.kern0x1b.ideaformat.bootstrap;

import com.intellij.formatting.service.CoreFormattingService;
import com.intellij.formatting.service.FormattingService;
import com.intellij.application.options.HtmlLanguageCodeStyleSettingsProvider;
import com.intellij.application.options.XmlLanguageCodeStyleSettingsProvider;
import com.intellij.ide.JavaLanguageCodeStyleSettingsProvider;
import com.intellij.json.JsonLanguage;
import com.intellij.json.formatter.JsonLanguageCodeStyleSettingsProvider;
import com.intellij.psi.codeStyle.LanguageCodeStyleSettingsProvider;
import org.jetbrains.yaml.settingsSync.YAMLLanguageCodeStyleSettingsProvider;
import com.intellij.json.JsonParserDefinition;
import com.intellij.json.formatter.JsonFormattingBuilderModel;
import com.intellij.lang.Language;
import com.intellij.lang.LanguageASTFactory;
import com.intellij.lang.LanguageFormatting;
import com.intellij.lang.LanguageParserDefinitions;
import com.intellij.lang.html.HTMLLanguage;
import com.intellij.lang.html.HTMLParserDefinition;
import com.intellij.lang.html.HtmlFormattingModelBuilder;
import com.intellij.lang.java.JavaFormattingModelBuilder;
import com.intellij.lang.java.JavaLanguage;
import com.intellij.lang.java.JavaParserDefinition;
import com.intellij.lang.properties.PropertiesLanguage;
import com.intellij.lang.properties.formatting.PropertiesFormattingModelBuilder;
import com.intellij.lang.properties.parsing.PropertiesParserDefinition;
import com.intellij.lang.properties.psi.impl.PropertiesASTFactory;
import com.intellij.lang.xhtml.XHTMLLanguage;
import com.intellij.lang.xhtml.XHTMLParserDefinition;
import com.intellij.lang.xhtml.XhtmlFormattingModelBuilder;
import com.intellij.lang.xml.XMLLanguage;
import com.intellij.lang.xml.XMLParserDefinition;
import com.intellij.lang.xml.XmlASTFactory;
import com.intellij.lang.xml.XmlFormattingModelBuilder;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.extensions.ExtensionPoint;
import com.intellij.openapi.extensions.impl.ExtensionsAreaImpl;
import com.intellij.psi.impl.source.tree.JavaASTFactory;
import lombok.experimental.UtilityClass;
import org.jetbrains.yaml.YAMLLanguage;
import org.jetbrains.yaml.YAMLParserDefinition;
import org.jetbrains.yaml.formatter.YAMLFormattingModelBuilder;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static io.github.kern0x1b.ideaformat.bootstrap.BootstrapLogger.debug;
import static io.github.kern0x1b.ideaformat.bootstrap.BootstrapLogger.skipped;
import static io.github.kern0x1b.ideaformat.bootstrap.BootstrapLogger.warn;

/**
 * Registrar for language-specific parser definitions, AST factories, and formatting builders.
 * Supports lazy loading of languages based on file extension.
 */
@UtilityClass
public class LanguageExtensionsRegistrar {

    private static final String COMPONENT = "Languages";

    /** Set of already registered language IDs for lazy loading */
    private static final Set<String> registeredLanguages = new HashSet<>();

    /** Flag indicating if core formatting service is registered */
    private static boolean formattingServiceRegistered = false;

    /**
     * Language groups for dependency management.
     * Some languages depend on others (e.g., HTML depends on XML).
     */
    public enum LanguageGroup {
        JAVA,
        XML,      // Also registers HTML/XHTML
        JSON,
        YAML,
        PROPERTIES
    }

    /**
     * Registers only the language needed for the given file.
     * This is the preferred method for lazy loading.
     *
     * @param fileName the file name to determine language
     * @param extensionArea the application extension area
     * @param rootDisposable the root disposable
     * @return true if a language was registered, false if already registered or unsupported
     */
    public static synchronized boolean registerLanguageForFile(String fileName,
                                                               ExtensionsAreaImpl extensionArea,
                                                               Disposable rootDisposable) {
        var group = getLanguageGroupForFile(fileName);
        if (group == null) {
            debug(COMPONENT, "No language group for file: " + fileName);
            return false;
        }

        return registerLanguageGroup(group, extensionArea, rootDisposable);
    }

    /**
     * Registers a specific language group with its dependencies.
     */
    public static synchronized boolean registerLanguageGroup(LanguageGroup group,
                                                             ExtensionsAreaImpl extensionArea,
                                                             Disposable rootDisposable) {
        // Always ensure formatting service is registered first
        if (!formattingServiceRegistered) {
            registerFormattingService(extensionArea, rootDisposable);
        }

        String groupId = group.name();
        if (registeredLanguages.contains(groupId)) {
            debug(COMPONENT, "Language already registered: " + groupId);
            return false;
        }

        debug(COMPONENT, "Registering language group: " + groupId);

        registerCodeStyleProviders(group, extensionArea, rootDisposable);

        switch (group) {
            case JAVA -> registerJava();
            case XML -> {
                registerXml();
                registerHtml(); // HTML depends on XML
            }
            case JSON -> registerJson();
            case YAML -> registerYaml();
            case PROPERTIES -> registerProperties();
        }

        registeredLanguages.add(groupId);
        debug(COMPONENT, "Language group registered: " + groupId);
        return true;
    }

    /**
     * Determines the language group for a given file name.
     *
     * @param fileName the file name
     * @return the language group, or null if unsupported
     */
    public static LanguageGroup getLanguageGroupForFile(String fileName) {
        if (fileName == null) return null;

        String lowerName = fileName.toLowerCase();

        // Extract extension
        int dotIndex = lowerName.lastIndexOf('.');
        if (dotIndex < 0) return null;

        String ext = lowerName.substring(dotIndex + 1);

        return switch (ext) {
            case "java" -> LanguageGroup.JAVA;
            case "xml", "xsd", "xsl", "xslt", "wsdl", "fxml", "pom" -> LanguageGroup.XML;
            case "html", "htm", "xhtml" -> LanguageGroup.XML; // HTML needs XML
            case "json" -> LanguageGroup.JSON;
            case "yaml", "yml" -> LanguageGroup.YAML;
            case "properties" -> LanguageGroup.PROPERTIES;
            default -> null;
        };
    }

    /**
     * Checks if a language group is already registered.
     */
    public static boolean isLanguageRegistered(LanguageGroup group) {
        return registeredLanguages.contains(group.name());
    }

    /**
     * Registers CoreFormattingService as the default formatting implementation.
     */
    private static void registerFormattingService(ExtensionsAreaImpl extensionArea, Disposable rootDisposable) {
        if (formattingServiceRegistered) return;

        try {
            ExtensionPoint<FormattingService> ep = extensionArea.getExtensionPoint("com.intellij.formattingService");
            ep.registerExtension(new CoreFormattingService(), rootDisposable);
            formattingServiceRegistered = true;
            debug(COMPONENT, "Registered CoreFormattingService");
        } catch (Exception e) {
            throw new IllegalStateException("Failed to register CoreFormattingService", e);
        }
    }

    /**
     * Registers the language code style providers of the IntelliJ platform, which carry the IDE's default
     * settings and the property mappers behind {@code .editorconfig} {@code ij_*} keys.
     */
    private static void registerCodeStyleProviders(LanguageGroup group,
                                                   ExtensionsAreaImpl extensionArea,
                                                   Disposable rootDisposable) {
        List<LanguageCodeStyleSettingsProvider> providers = switch (group) {
            case JAVA -> List.of(new JavaLanguageCodeStyleSettingsProvider());
            case XML -> List.of(new XmlLanguageCodeStyleSettingsProvider(), new HtmlLanguageCodeStyleSettingsProvider());
            case JSON -> List.of(new JsonLanguageCodeStyleSettingsProvider());
            case YAML -> List.of(new YAMLLanguageCodeStyleSettingsProvider());
            case PROPERTIES -> List.of(newNonPublicProvider("com.intellij.lang.properties.codeStyle.PropertiesLanguageCodeStyleSettingsProvider"));
        };
        ExtensionPoint<LanguageCodeStyleSettingsProvider> extensionPoint =
                extensionArea.getExtensionPoint("com.intellij.langCodeStyleSettingsProvider");
        for (var provider : providers) {
            extensionPoint.registerExtension(provider, rootDisposable);
        }
    }

    /**
     * The platform caches the list of language code style providers on first use; drop that cache after a
     * language group added providers.
     */
    public static void invalidateCodeStyleProviderCache() {
        try {
            var serviceClass = Class.forName("com.intellij.psi.codeStyle.LanguageCodeStyleSettingsProviderService");
            var service = ApplicationManager.getApplication().getService(serviceClass);
            var cache = serviceClass.getDeclaredField("allProviders");
            cache.setAccessible(true);
            cache.set(service, null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot reset the language code style provider cache", e);
        }
    }

    private static LanguageCodeStyleSettingsProvider newNonPublicProvider(String className) {
        try {
            var constructor = Class.forName(className).getDeclaredConstructor();
            constructor.setAccessible(true);
            return (LanguageCodeStyleSettingsProvider) constructor.newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot create code style provider " + className, e);
        }
    }

    /**
     * Registers Java language support.
     */
    @SuppressWarnings("deprecation")
    private static void registerJava() {
        if (registeredLanguages.contains("JAVA_INTERNAL")) return;

        try {
            LanguageParserDefinitions.INSTANCE.addExplicitExtension(JavaLanguage.INSTANCE, new JavaParserDefinition());
            LanguageASTFactory.INSTANCE.addExplicitExtension(JavaLanguage.INSTANCE, new JavaASTFactory());
            LanguageFormatting.INSTANCE.addExplicitExtension(JavaLanguage.INSTANCE, new JavaFormattingModelBuilder());

            tryRegisterSyntaxDefinition(JavaLanguage.INSTANCE,
                    "com.intellij.java.frontback.psi.impl.syntax.JavaSyntaxDefinitionExtension");
            tryRegisterElementTypeConverter(JavaLanguage.INSTANCE,
                    "com.intellij.lang.java.syntax.JavaElementTypeConverterExtension");

            registeredLanguages.add("JAVA_INTERNAL");
            debug(COMPONENT, "Registered Java");
        } catch (Exception e) {
            throw new IllegalStateException("Failed to register Java", e);
        }
    }

    /**
     * Registers XML language support.
     */
    private static void registerXml() {
        if (registeredLanguages.contains("XML_INTERNAL")) return;

        try {
            LanguageParserDefinitions.INSTANCE.addExplicitExtension(XMLLanguage.INSTANCE, new XMLParserDefinition());
            LanguageASTFactory.INSTANCE.addExplicitExtension(XMLLanguage.INSTANCE, new XmlASTFactory());
            LanguageFormatting.INSTANCE.addExplicitExtension(XMLLanguage.INSTANCE, new XmlFormattingModelBuilder());

            tryRegisterSyntaxDefinition(XMLLanguage.INSTANCE,
                    "com.intellij.lang.xml.XmlSyntaxDefinitionExtension");
            tryRegisterElementTypeConverter(XMLLanguage.INSTANCE,
                    "com.intellij.psi.xml.XmlElementTypeConverterExtension");

            registeredLanguages.add("XML_INTERNAL");
            debug(COMPONENT, "Registered XML");
        } catch (Exception e) {
            throw new IllegalStateException("Failed to register XML", e);
        }
    }

    /**
     * Registers HTML and XHTML language support.
     */
    private static void registerHtml() {
        if (registeredLanguages.contains("HTML_INTERNAL")) return;

        // HTML depends on XML
        registerXml();

        try {
            LanguageParserDefinitions.INSTANCE.addExplicitExtension(HTMLLanguage.INSTANCE, new HTMLParserDefinition());
            LanguageFormatting.INSTANCE.addExplicitExtension(HTMLLanguage.INSTANCE, new HtmlFormattingModelBuilder());

            LanguageParserDefinitions.INSTANCE.addExplicitExtension(XHTMLLanguage.INSTANCE, new XHTMLParserDefinition());
            LanguageFormatting.INSTANCE.addExplicitExtension(XHTMLLanguage.INSTANCE, new XhtmlFormattingModelBuilder());

            registeredLanguages.add("HTML_INTERNAL");
            debug(COMPONENT, "Registered HTML/XHTML");
        } catch (Exception e) {
            throw new IllegalStateException("Failed to register HTML", e);
        }
    }

    /**
     * Registers JSON language support.
     */
    private static void registerJson() {
        if (registeredLanguages.contains("JSON_INTERNAL")) return;

        try {
            var jsonLanguage = JsonLanguage.INSTANCE;
            LanguageParserDefinitions.INSTANCE.addExplicitExtension(jsonLanguage, new JsonParserDefinition());
            LanguageFormatting.INSTANCE.addExplicitExtension(jsonLanguage, new JsonFormattingBuilderModel());

            tryRegisterSyntaxDefinition(jsonLanguage, "com.intellij.json.syntax.JsonLanguageDefinition");
            tryRegisterElementTypeConverter(jsonLanguage, "com.intellij.json.JsonFileTypeConverterFactory");
            tryRegisterElementTypeConverter(jsonLanguage, "com.intellij.json.psi.JsonElementTypeConverterFactory");

            registeredLanguages.add("JSON_INTERNAL");
            debug(COMPONENT, "Registered JSON");
        } catch (Exception e) {
            throw new IllegalStateException("Failed to register JSON", e);
        }
    }

    /**
     * Registers Properties file language support.
     */
    private static void registerProperties() {
        if (registeredLanguages.contains("PROPERTIES_INTERNAL")) return;

        try {
            LanguageParserDefinitions.INSTANCE.addExplicitExtension(PropertiesLanguage.INSTANCE, new PropertiesParserDefinition());
            // Creates the key and value nodes the properties formatting model looks for; without it only the
            // separators are formatted and line breaks between properties are lost
            LanguageASTFactory.INSTANCE.addExplicitExtension(PropertiesLanguage.INSTANCE, new PropertiesASTFactory());
            LanguageFormatting.INSTANCE.addExplicitExtension(PropertiesLanguage.INSTANCE, new PropertiesFormattingModelBuilder());

            registeredLanguages.add("PROPERTIES_INTERNAL");
            debug(COMPONENT, "Registered Properties");
        } catch (Exception e) {
            throw new IllegalStateException("Failed to register Properties", e);
        }
    }

    /**
     * Registers YAML language support.
     */
    private static void registerYaml() {
        if (registeredLanguages.contains("YAML_INTERNAL")) return;

        try {
            LanguageParserDefinitions.INSTANCE.addExplicitExtension(YAMLLanguage.INSTANCE, new YAMLParserDefinition());
            LanguageFormatting.INSTANCE.addExplicitExtension(YAMLLanguage.INSTANCE, new YAMLFormattingModelBuilder());

            tryRegisterSyntaxDefinition(YAMLLanguage.INSTANCE, "com.intellij.yaml.syntax.YamlSyntaxDefinitionExtension");
            tryRegisterElementTypeConverter(YAMLLanguage.INSTANCE, "org.jetbrains.yaml.YamlElementTypeConverterFactory");
            tryRegisterElementTypeConverter(YAMLLanguage.INSTANCE, "org.jetbrains.yaml.YamlFileElementTypeConverterFactory");

            registeredLanguages.add("YAML_INTERNAL");
            debug(COMPONENT, "Registered YAML");
        } catch (Exception e) {
            throw new IllegalStateException("Failed to register YAML", e);
        }
    }


    private static void tryRegisterSyntaxDefinition(Language language, String className) {
        try {
            var definitionsClass = Class.forName("com.intellij.platform.syntax.psi.LanguageSyntaxDefinitions");
            var getInstance = definitionsClass.getDeclaredMethod("getINSTANCE");
            var syntaxDefinitions = getInstance.invoke(null);

            var syntaxDefClass = Class.forName(className);
            var syntaxDefInstance = syntaxDefClass.getDeclaredConstructor().newInstance();

            var addMethod = syntaxDefinitions.getClass().getMethod("addExplicitExtension", Language.class, Object.class);
            addMethod.invoke(syntaxDefinitions, language, syntaxDefInstance);
        } catch (ClassNotFoundException e) {
            skipped(COMPONENT, "SyntaxDefinition for " + language.getID(), "IDEA 2025.x API not available");
        } catch (Exception e) {
            skipped(COMPONENT, "SyntaxDefinition for " + language.getID(), e.getMessage());
        }
    }

    private static void tryRegisterElementTypeConverter(Language language, String className) {
        try {
            var convertersClass = Class.forName("com.intellij.platform.syntax.psi.ElementTypeConverters");
            var getInstance = convertersClass.getDeclaredMethod("getInstance");
            var converters = getInstance.invoke(null);

            var converterFactoryClass = Class.forName(className);
            var languageFactory = converterFactoryClass.getDeclaredConstructor().newInstance();
            var languageGetConverterMethod = converterFactoryClass.getMethod("getElementTypeConverter");
            var languageConverter = languageGetConverterMethod.invoke(languageFactory);

            var commonFactoryClass = Class.forName("com.intellij.platform.syntax.psi.CommonElementTypeConverterFactory");
            var commonFactory = commonFactoryClass.getDeclaredConstructor().newInstance();
            var commonGetConverterMethod = commonFactoryClass.getMethod("getElementTypeConverter");
            var commonConverter = commonGetConverterMethod.invoke(commonFactory);

            var compositeClass = Class.forName("com.intellij.platform.syntax.psi.CompositeElementTypeConverter");
            var compositeConstructor = compositeClass.getConstructor(List.class);
            compositeConstructor.setAccessible(true);
            var compositeConverter = compositeConstructor.newInstance(List.of(languageConverter, commonConverter));

            var factoryClass = Class.forName("com.intellij.platform.syntax.psi.ElementTypeConverterFactory");
            InvocationHandler handler = (proxy, method, args) -> {
                if ("getElementTypeConverter".equals(method.getName())) {
                    return compositeConverter;
                }
                return null;
            };
            var factoryProxy = Proxy.newProxyInstance(factoryClass.getClassLoader(), new Class<?>[]{factoryClass}, handler);

            var addMethod = converters.getClass().getMethod("addExplicitExtension", Language.class, Object.class);
            addMethod.invoke(converters, language, factoryProxy);
        } catch (ClassNotFoundException e) {
            skipped(COMPONENT, "ElementTypeConverter for " + language.getID(), "class not found");
        } catch (Exception e) {
            tryRegisterElementTypeConverterSimple(language, className);
        }
    }

    private static void tryRegisterElementTypeConverterSimple(Language language, String className) {
        try {
            var convertersClass = Class.forName("com.intellij.platform.syntax.psi.ElementTypeConverters");
            var getInstance = convertersClass.getDeclaredMethod("getInstance");
            var converters = getInstance.invoke(null);

            var converterFactoryClass = Class.forName(className);
            var languageFactory = converterFactoryClass.getDeclaredConstructor().newInstance();

            var addMethod = converters.getClass().getMethod("addExplicitExtension", Language.class, Object.class);
            addMethod.invoke(converters, language, languageFactory);
        } catch (Exception e) {
            skipped(COMPONENT, "ElementTypeConverter (simple) for " + language.getID(), e.getMessage());
        }
    }

    /**
     * Resets the registrar state. Used for testing.
     */
    public static synchronized void reset() {
        registeredLanguages.clear();
        formattingServiceRegistered = false;
    }
}
