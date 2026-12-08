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
package tv.phantombot.console;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;

import org.springframework.stereotype.Component;

import io.netty.util.internal.logging.InternalLoggerFactory;
import io.netty.util.internal.logging.JdkLoggerFactory;
import reactor.util.Loggers;
import tv.phantombot.app.DebugSettings;
import tv.phantombot.console.slf4j.ConsoleServiceProvider;

/**
 * Sets up the logging of the JDK and the libraries when the bot starts
 *
 * @author mcawful
 */
@Component
public final class LoggingSetup {

    private final DebugSettings debugSettings;

    /**
     * Constructor
     *
     * @param debugSettings the {@link DebugSettings}
     */
    LoggingSetup(DebugSettings debugSettings) {
        this.debugSettings = debugSettings;
    }

    /**
     * Turns off the Netty DNS resolver warnings, and turns on the Reactor, JDK and library debug output if asked
     */
    public void apply() {
        tv.phantombot.console.debug.println("Disable netty resolver warnings");
        java.util.logging.Logger l = java.util.logging.Logger.getLogger("io.netty.resolver.dns.DefaultDnsServerAddressStreamProvider");
        l.setLevel(java.util.logging.Level.OFF);

        if (this.debugSettings.reactorDebug()) {
            tv.phantombot.console.debug.println("Enable reactor debug");
            Loggers.useVerboseConsoleLoggers();
        }

        if (this.debugSettings.internalDebug()) {
            tv.phantombot.console.debug.println("Enable JDK debug");
            java.util.logging.Logger root = java.util.logging.Logger.getLogger("");
            root.setLevel(java.util.logging.Level.ALL);
            for (java.util.logging.Handler handler : root.getHandlers()) {
                handler.setLevel(java.util.logging.Level.ALL);
            }
            System.out.println("level set: " + java.util.logging.Level.ALL.getName());
            InternalLoggerFactory.setDefaultFactory(JdkLoggerFactory.INSTANCE);
            ConsoleServiceProvider.setDebugEnabled(true);
        }
    }

    /**
     * Removes the placeholder file that keeps the {@code logs} folder in the release zip
     */
    public void removePlaceholder() {
        try {
            Files.deleteIfExists(Paths.get("./logs/.placeholder"));
        } catch (IOException ex) {
        }
    }
}
