package io.github.kern0x1b.ideaformat.bootstrap;

import lombok.experimental.UtilityClass;

import java.io.PrintStream;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Internal logger for bootstrap operations.
 *
 * <p>This logger is used during IntelliJ Platform initialization when the standard
 * logging infrastructure is not yet available. It provides debug-level logging
 * that can be enabled via the system property {@code formatter.debug=true}.</p>
 *
 * <h2>Enabling Debug Output</h2>
 * <pre>{@code
 * java -Dformatter.debug=true -jar formatter.jar MyClass.java
 * }</pre>
 *
 * <p>Warnings and errors always go to stderr; debug messages (every registration step, including the platform's
 * extension points that are kept because they already exist) only with {@code -Dformatter.debug=true}.
 * Nothing the bootstrap needs is skipped silently: a failed step stops the run.</p>
 *
 * @see FormatterBootstrap
 */
@UtilityClass
public class BootstrapLogger {

    private static final boolean DEBUG_ENABLED = Boolean.getBoolean("formatter.debug");
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");
    private static final PrintStream OUT = System.err;

    /**
     * Logs a debug message. Only printed when {@code -Dformatter.debug=true}.
     *
     * @param component the component name (e.g., "ServicesRegistrar")
     * @param message   the message to log
     */
    public static void debug(String component, String message) {
        if (DEBUG_ENABLED) {
            log("DEBUG", component, message);
        }
    }

    /**
     * Logs a warning message. Always printed to stderr.
     *
     * @param component the component name
     * @param message   the warning message
     */
    public static void warn(String component, String message) {
        log("WARN", component, message);
    }

    /**
     * Logs a warning with exception details.
     *
     * @param component the component name
     * @param message   the warning message
     * @param throwable the exception that caused the warning
     */
    public static void warn(String component, String message, Throwable throwable) {
        log("WARN", component, message + " - " + throwable.getClass().getSimpleName() + ": " + throwable.getMessage());
        if (DEBUG_ENABLED) {
            throwable.printStackTrace(OUT);
        }
    }

    /**
     * Logs an error message. Always printed to stderr.
     *
     * @param component the component name
     * @param message   the error message
     * @param throwable the exception that caused the error
     */
    public static void error(String component, String message, Throwable throwable) {
        log("ERROR", component, message);
        if (DEBUG_ENABLED) {
            throwable.printStackTrace(OUT);
        }
    }

    private static void log(String level, String component, String message) {
        var timestamp = LocalDateTime.now().format(TIME_FORMAT);
        OUT.printf("[%s] %5s [%s] %s%n", timestamp, level, component, message);
    }
}
