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

import org.slf4j.ILoggerFactory;
import org.slf4j.IMarkerFactory;
import org.slf4j.helpers.BasicMarkerFactory;
import org.slf4j.helpers.NOPMDCAdapter;
import org.slf4j.spi.MDCAdapter;
import org.slf4j.spi.SLF4JServiceProvider;

/**
 * The SLF4J provider of the bot, found by SLF4J through {@code META-INF/services}: the libraries that log through SLF4J (Netty, Reactor,
 * Discord4J, Spring, jOOQ, the MariaDB driver) write their warnings and errors to the bot's logs
 *
 * @author mcawful
 */
public final class ConsoleServiceProvider implements SLF4JServiceProvider {

    /**
     * The SLF4J API version this provider is written for
     */
    public static final String REQUESTED_API_VERSION = "2.0.99";

    private ILoggerFactory loggerFactory;
    private IMarkerFactory markerFactory;
    private MDCAdapter mdcAdapter;

    /**
     * Constructor, for SLF4J
     */
    public ConsoleServiceProvider() {
    }

    /**
     * Turns the debug and trace lines of the libraries on or off; they are off until this is called
     *
     * @param enabled {@code true} to write them through {@link tv.phantombot.console.debug}
     */
    public static void setDebugEnabled(boolean enabled) {
        ConsoleLogger.setDebugEnabled(enabled);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public ILoggerFactory getLoggerFactory() {
        return this.loggerFactory;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public IMarkerFactory getMarkerFactory() {
        return this.markerFactory;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public MDCAdapter getMDCAdapter() {
        return this.mdcAdapter;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getRequestedApiVersion() {
        return REQUESTED_API_VERSION;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void initialize() {
        this.loggerFactory = new ConsoleLoggerFactory();
        this.markerFactory = new BasicMarkerFactory();
        this.mdcAdapter = new NOPMDCAdapter();
    }
}
