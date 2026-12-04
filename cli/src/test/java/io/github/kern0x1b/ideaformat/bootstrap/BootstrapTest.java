package io.github.kern0x1b.ideaformat.bootstrap;

import com.intellij.openapi.util.registry.Registry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;

@DisplayName("Platform bootstrap")
class BootstrapTest {

    @Test
    @DisplayName("the registry keys the Java formatter reads are set, not silently missing")
    void registryKeysAreSet() {
        FormatterBootstrap.initialize();

        // Registry.is(String) throws MissingResourceException for a key nobody registered
        assertFalse(Registry.is("java.formatter.chained.calls.pre212.compatibility"));
    }
}
