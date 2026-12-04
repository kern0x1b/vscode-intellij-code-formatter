package io.github.kern0x1b.ideaformat.bootstrap;

import com.intellij.openapi.extensions.ExtensionPoint;
import com.intellij.openapi.extensions.impl.ExtensionsAreaImpl;
import com.intellij.openapi.util.JDOMUtil;
import org.jdom.Element;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

import static io.github.kern0x1b.ideaformat.bootstrap.BootstrapLogger.debug;

/**
 * Registers extension points declared by the IntelliJ module descriptors ({@code intellij.*.xml} at the root of every
 * platform jar) instead of a hand-maintained list, so a platform upgrade does not need new extension point names.
 *
 * <p>Only the declarations are read; no extensions are registered here. Language support registers its own
 * extensions in {@link LanguageExtensionsRegistrar}.</p>
 */
final class DescriptorExtensionPoints {

    private static final String COMPONENT = "ExtensionPoints";
    private static final Pattern MODULE_DESCRIPTOR = Pattern.compile("(intellij\\.[^/]+|META-INF/[^/]+)\\.xml");
    private static final String PROJECT_AREA = "IDEA_PROJECT";

    private DescriptorExtensionPoints() {
    }

    private record Declaration(String name, String className, ExtensionPoint.Kind kind, boolean dynamic,
                               boolean projectLevel) {
    }

    private static List<Declaration> declarations;

    /**
     * Registers the extension points that module descriptors on the class path declare for the given area.
     *
     * @param area         application or project extension area
     * @param projectLevel whether {@code area} is the project area
     * @throws IllegalStateException if a class path entry cannot be read or a descriptor is malformed
     */
    static synchronized void registerAll(ExtensionsAreaImpl area, boolean projectLevel) {
        if (declarations == null) {
            declarations = readDeclarations();
        }
        var registered = 0;
        for (var declaration : declarations) {
            if (declaration.projectLevel() == projectLevel && !area.hasExtensionPoint(declaration.name())) {
                area.registerExtensionPoint(declaration.name(), declaration.className(), declaration.kind(),
                        declaration.dynamic());
                registered++;
            }
        }
        debug(COMPONENT, "Registered " + registered + " extension points from module descriptors");
    }

    private static List<Declaration> readDeclarations() {
        var result = new ArrayList<Declaration>();
        for (var entry : System.getProperty("java.class.path").split(File.pathSeparator)) {
            if (!entry.endsWith(".jar")) {
                continue;
            }
            try (var jar = new ZipFile(entry)) {
                var entries = jar.entries();
                while (entries.hasMoreElements()) {
                    var zipEntry = entries.nextElement();
                    if (MODULE_DESCRIPTOR.matcher(zipEntry.getName()).matches()) {
                        try (var stream = jar.getInputStream(zipEntry)) {
                            readDescriptor(stream, zipEntry.getName(), result);
                        }
                    }
                }
            } catch (IOException e) {
                throw new UncheckedIOException("Cannot read class path entry " + entry, e);
            }
        }
        return result;
    }

    private static void readDescriptor(InputStream stream, String descriptorName, List<Declaration> result)
            throws IOException {
        Element root;
        try {
            root = JDOMUtil.load(stream);
        } catch (Exception e) {
            throw new IllegalStateException("Malformed module descriptor " + descriptorName, e);
        }
        for (var extensionPoints : root.getChildren("extensionPoints")) {
            for (var extensionPoint : extensionPoints.getChildren("extensionPoint")) {
                var name = extensionPoint.getAttributeValue("qualifiedName");
                if (name == null) {
                    name = "com.intellij." + extensionPoint.getAttributeValue("name");
                }
                var dynamic = Boolean.parseBoolean(extensionPoint.getAttributeValue("dynamic", "false"));
                var projectLevel = PROJECT_AREA.equals(extensionPoint.getAttributeValue("area"));
                var interfaceName = extensionPoint.getAttributeValue("interface");
                var beanClass = extensionPoint.getAttributeValue("beanClass");
                if (interfaceName != null) {
                    result.add(new Declaration(name, interfaceName, ExtensionPoint.Kind.INTERFACE, dynamic, projectLevel));
                } else if (beanClass != null) {
                    result.add(new Declaration(name, beanClass, ExtensionPoint.Kind.BEAN_CLASS, dynamic, projectLevel));
                }
            }
        }
    }
}
