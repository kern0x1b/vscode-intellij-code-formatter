package io.github.kern0x1b.ideaformat.bootstrap;

import com.intellij.mock.MockProject;
import com.intellij.openapi.extensions.ExtensionPoint;
import com.intellij.openapi.extensions.impl.ExtensionsAreaImpl;
import lombok.experimental.UtilityClass;

import static io.github.kern0x1b.ideaformat.bootstrap.BootstrapLogger.debug;

/**
 * Registrar for IntelliJ Platform extension points required for standalone formatting.
 *
 * <p>Extension points are the plugin infrastructure of IntelliJ IDEA - they allow
 * plugins to extend IDE functionality. For standalone formatting, we need to
 * manually register the extension points that would normally be loaded from
 * plugin.xml descriptors.</p>
 *
 * <h2>Why Extension Points Are Required</h2>
 * <p>The formatting engine queries extension points to find:</p>
 * <ul>
 *     <li><b>langCodeStyleSettingsProvider</b> - language-specific formatting settings</li>
 *     <li><b>formattingService</b> - the actual formatting implementation</li>
 *     <li><b>preFormatProcessor/postFormatProcessor</b> - pre/post processing hooks</li>
 *     <li><b>lang.formatter</b> - FormattingModelBuilder for each language</li>
 * </ul>
 *
 * <h2>Registration Order</h2>
 * <p>Application-level extension points must be registered before project-level ones,
 * as project extension areas inherit from the application area.</p>
 *
 * @see FormatterBootstrap
 * @see LanguageExtensionsRegistrar
 */
@UtilityClass
public class ExtensionPointsRegistrar {

    private static final String COMPONENT = "ExtensionPoints";

    /**
     * Registers all required application-level extension points.
     *
     * <p>Application-level extension points are shared across all projects.
     * These include language-agnostic services like file types and code style providers.</p>
     *
     * @param area the application extension area obtained from {@link HeadlessMockApplication#getExtensionArea()}
     */
    public static void registerApplicationExtensionPoints(ExtensionsAreaImpl area) {
        debug(COMPONENT, "Registering application extension points");

        DescriptorExtensionPoints.registerAll(area, false);

        // Code style extension points - required for formatting settings management
        registerUnlessPresent(area, "com.intellij.fileIndentOptionsProvider",
                "com.intellij.psi.codeStyle.FileIndentOptionsProvider");
        registerUnlessPresent(area, "com.intellij.langCodeStyleSettingsProvider",
                "com.intellij.psi.codeStyle.LanguageCodeStyleSettingsProvider");
        registerUnlessPresent(area, "com.intellij.codeStyleSettingsProvider",
                "com.intellij.psi.codeStyle.CodeStyleSettingsProvider");

        // Formatting pipeline extension points
        registerUnlessPresent(area, "com.intellij.lang.formatter",
                "com.intellij.formatting.FormattingModelBuilder");
        registerUnlessPresent(area, "com.intellij.formattingService",
                "com.intellij.formatting.service.FormattingService");
        registerUnlessPresent(area, "com.intellij.lang.formatter.restriction",
                "com.intellij.lang.LanguageFormattingRestriction");

        // Pre/post processors - modify code before/after main formatting pass
        registerUnlessPresent(area, "com.intellij.externalFormatProcessor",
                "com.intellij.psi.codeStyle.ExternalFormatProcessor");
        registerUnlessPresent(area, "com.intellij.postFormatProcessor",
                "com.intellij.psi.impl.source.codeStyle.PostFormatProcessor");
        registerUnlessPresent(area, "com.intellij.preFormatProcessor",
                "com.intellij.psi.impl.source.codeStyle.PreFormatProcessor");

        // PSI infrastructure extension points
        registerUnlessPresent(area, "com.intellij.lang.parserDefinition",
                "com.intellij.lang.ParserDefinition");
        registerUnlessPresent(area, "com.intellij.fileType",
                "com.intellij.openapi.fileTypes.FileType");
        registerUnlessPresent(area, "com.intellij.lang.psiAugmentProvider",
                "com.intellij.psi.augment.PsiAugmentProvider");
        registerUnlessPresent(area, "com.intellij.psi.treeChangePreprocessor",
                "com.intellij.psi.impl.PsiTreeChangePreprocessor");

        // Document and smart pointer extension points
        registerUnlessPresent(area, "com.intellij.documentWriteAccessGuard",
                "com.intellij.openapi.editor.impl.DocumentWriteAccessGuard");
        registerUnlessPresent(area, "com.intellij.smartPointer.anchorProvider",
                "com.intellij.psi.impl.smartPointers.SmartPointerAnchorProvider");


        // Multiverse support (for multi-context code insight)
        registerUnlessPresent(area, "com.intellij.multiverseEnabler",
                "com.intellij.codeInsight.multiverse.MultiverseEnabler");

        // Meta language and injection support
        registerUnlessPresent(area, "com.intellij.metaLanguage",
                "com.intellij.lang.MetaLanguage");
        registerUnlessPresent(area, "com.intellij.languageInjector",
                "com.intellij.psi.LanguageInjector");

        debug(COMPONENT, "Application extension points registered");
    }

    /**
     * Registers all required project-level extension points.
     *
     * <p>Project-level extension points are scoped to individual projects.
     * For standalone formatting we only have one mock project, but the
     * infrastructure still requires these extension points to be present.</p>
     *
     * @param project the mock project instance
     */
    public static void registerProjectExtensionPoints(MockProject project) {
        debug(COMPONENT, "Registering project extension points");

        var projectArea = project.getExtensionArea();

        DescriptorExtensionPoints.registerAll(projectArea, true);

        // PSI tree change listeners - notified when PSI structure changes during formatting
        registerUnlessPresent(projectArea, "com.intellij.psi.treeChangePreprocessor",
                "com.intellij.psi.impl.PsiTreeChangePreprocessor");
        registerUnlessPresent(projectArea, "com.intellij.psi.treeChangeListener",
                "com.intellij.psi.PsiTreeChangeListener");

        // Multi-host injection - for languages embedded in other languages (e.g., SQL in Java strings)
        registerUnlessPresent(projectArea, "com.intellij.multiHostInjector",
                "com.intellij.lang.injection.MultiHostInjector");

        debug(COMPONENT, "Project extension points registered");
    }

    /**
     * Registers an extension point unless the platform classes have already registered it.
     *
     * <p>Several points (for example {@code com.intellij.fileType}) are registered by the platform itself when its
     * area is created; registering them again would fail, so the existing point is kept. That is not a skipped
     * feature, and it is shown with {@code -Dformatter.debug=true}. Any other failure stops the run. We use INTERFACE
     * kind which allows multiple extensions to be registered for the same point.</p>
     *
     * @param area           the extension area (application or project level)
     * @param name           the extension point name (e.g., "com.intellij.lang.formatter")
     * @param interfaceClass the interface class that extensions must implement
     */
    private static void registerUnlessPresent(ExtensionsAreaImpl area, String name, String interfaceClass) {
        try {
            if (area.hasExtensionPoint(name)) {
                debug(COMPONENT, "Extension point " + name + " already registered by the platform, kept");
                return;
            }
            area.registerExtensionPoint(name, interfaceClass, ExtensionPoint.Kind.INTERFACE, true);
        } catch (Exception e) {
            throw new IllegalStateException("Cannot register the extension point " + name, e);
        }
    }
}
