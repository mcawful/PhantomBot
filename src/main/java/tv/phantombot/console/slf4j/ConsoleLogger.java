/*
 * Copyright (C) 2016-2026 phantombot.github.io/PhantomBot
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package tv.phantombot.console.slf4j;

import java.util.Set;

import org.slf4j.Marker;
import org.slf4j.event.Level;
import org.slf4j.helpers.LegacyAbstractLogger;
import org.slf4j.helpers.MessageFormatter;

import tv.phantombot.app.RuntimeFlags;
import tv.phantombot.console.LogFilter;

/**
 * Writes the log lines of a library through the bot's console output: errors to {@link tv.phantombot.console.err}, warnings to
 * {@link tv.phantombot.console.warn}, and debug and trace lines to {@link tv.phantombot.console.debug} when library debug output is on.
 * Info lines are dropped. Every line is passed through {@link LogFilter} and starts with the name of the logger
 *
 * @author mcawful
 */
final class ConsoleLogger extends LegacyAbstractLogger {

    private static final long serialVersionUID = 1L;

    /**
     * Loggers that are never written: jOOQ's statement log, and the Netty DNS resolver, whose warnings {@code LoggingSetup} also turns
     * off when Netty logs through the JDK
     */
    private static final Set<String> DENIED = Set.of("org.jooq.tools.LoggerListener", "io.netty.resolver.dns.DefaultDnsServerAddressStreamProvider");

    /**
     * Set while a line is written, so that a log call made while writing it is dropped
     */
    private static final ThreadLocal<Boolean> WRITING = ThreadLocal.withInitial(() -> false);

    private static volatile boolean debugEnabled = false;

    private final boolean denied;
    private final boolean debugDenied;

    /**
     * Constructor
     *
     * @param name the logger name
     */
    ConsoleLogger(String name) {
        this.name = name;
        this.denied = DENIED.contains(name);
        // jOOQ adds a listener that logs every SQL statement when its debug output is on
        this.debugDenied = this.denied || name.startsWith("org.jooq");
    }

    /**
     * Turns the debug and trace lines of the libraries on or off
     *
     * @param enabled {@code true} to write them
     */
    static void setDebugEnabled(boolean enabled) {
        debugEnabled = enabled;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isTraceEnabled() {
        return debugEnabled && !this.debugDenied;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isDebugEnabled() {
        return debugEnabled && !this.debugDenied;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isInfoEnabled() {
        return false;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isWarnEnabled() {
        return !this.denied;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isErrorEnabled() {
        return !this.denied;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    protected String getFullyQualifiedCallerName() {
        return null;
    }

    /**
     * Writes a line; the console gets only the class and message of the exception unless debug output is on, the log the whole stack trace
     *
     * @param level the level
     * @param marker the marker; not used
     * @param messagePattern the message, with {@code {}} for each argument
     * @param arguments the arguments
     * @param throwable the exception; {@code null} if there is none
     */
    @Override
    protected void handleNormalizedLoggingCall(Level level, Marker marker, String messagePattern, Object[] arguments, Throwable throwable) {
        if (WRITING.get()) {
            return;
        }

        WRITING.set(true);
        try {
            String message = "[" + this.name + "] " + MessageFormatter.basicArrayFormat(messagePattern, arguments);
            String full = LogFilter.filter(throwable == null ? message : message + System.lineSeparator()
                    + tv.phantombot.console.err.getStackTrace(throwable));
            String console = RuntimeFlags.isDebugging() || throwable == null ? full : LogFilter.filter(message + " (" + throwable + ")");

            switch (level) {
                case ERROR -> tv.phantombot.console.err.println(console, false, full);
                case WARN -> tv.phantombot.console.warn.println(console, false, full);
                case DEBUG, TRACE -> tv.phantombot.console.debug.println(full, true, full);
                case INFO -> {
                }
            }
        } finally {
            WRITING.set(false);
        }
    }
}
