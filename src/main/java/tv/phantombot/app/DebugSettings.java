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
package tv.phantombot.app;

import org.springframework.stereotype.Component;

import tv.phantombot.config.CaselessProperties;

/**
 * The debug settings from {@code botlogin.txt}
 * <p>
 * Each value is read again at each call. {@code debugon} and {@code debuglog} are applied at startup, through {@link RuntimeFlags}
 *
 * @author mcawful
 */
@Component
public final class DebugSettings {

    private final CaselessProperties caselessProperties;

    /**
     * Constructor
     *
     * @param caselessProperties the bot's settings
     */
    public DebugSettings(CaselessProperties caselessProperties) {
        this.caselessProperties = caselessProperties;
    }

    /**
     * Returns whether debug output is turned on
     *
     * @return {@code true} if {@code debugon} is on
     */
    public boolean debugOn() {
        /**
         * @botproperty debugon - If `true`, enables debug output. Default `false`
         * @botpropertycatsort debugon 10 900 Debug
         * @botpropertyrestart debugon
         */
        return this.caselessProperties.getPropertyAsBoolean("debugon", false);
    }

    /**
     * Returns whether debug output goes to the log only
     *
     * @return {@code true} if {@code debuglog} is on
     */
    public boolean debugLog() {
        /**
         * @botproperty debuglog - If `true`, debug output is sent to log only, not the console. Default `false`
         * @botpropertycatsort debuglog 20 900 Debug
         * @botpropertyrestart debuglog
         */
        return this.caselessProperties.getPropertyAsBoolean("debuglog", false);
    }

    /**
     * Returns whether a heap dump is made when the bot runs out of memory
     *
     * @return {@code true} unless {@code dumpheaponoom} is off
     */
    public boolean dumpHeapOnOom() {
        /**
         * @botproperty dumpheaponoom - If `false`, PhantomBot will not attempt to create a heap dump when an `OutOfMemoryError` occurs. Defaults to `true`.
         * @botpropertycatsort dumpheaponoom 900 900 Debug
         */
        return this.caselessProperties.getPropertyAsBoolean("dumpheaponoom", true);
    }

    /**
     * Returns whether Reactor's own debug output is turned on
     *
     * @return {@code true} if {@code reactordebug} is on
     */
    public boolean reactorDebug() {
        /**
         * @botproperty reactordebug - If `true`, internal debugging for Reactor HTTP and WS processing is sent to the console. Default `false`
         * @botpropertycatsort reactordebug 300 900 Debug
         * @botpropertyrestart reactordebug
         */
        return this.caselessProperties.getPropertyAsBoolean("reactordebug", false);
    }

    /**
     * Returns whether the debug output of the JDK and the libraries is turned on
     *
     * @return {@code true} if {@code internaldebug} is on
     */
    public boolean internalDebug() {
        /**
         * @botproperty internaldebug - If `true`, internal debug output from the JDK and the libraries is sent to the console and the debug log. Warnings and errors of the libraries are always logged. Default `false`
         * @botpropertycatsort internaldebug 500 900 Debug
         * @botpropertyrestart internaldebug
         */
        return this.caselessProperties.getPropertyAsBoolean("internaldebug", false);
    }

    /**
     * Returns whether DNS lookups are written to the debug output
     *
     * @return {@code true} if {@code dnsdebug} is on
     */
    public boolean dnsDebug() {
        /**
         * @botproperty dnsdebug - If `true`, prints debugging info about DNS resolution to the debug log. Default `false`
         * @botpropertycatsort dnsdebug 800 900 Debug
         */
        return this.caselessProperties.getPropertyAsBoolean("dnsdebug", false);
    }

    /**
     * Returns whether HTTP requests are written to the debug log
     *
     * @return {@code true} if {@code httpclientdebug} is on
     */
    public boolean httpClientDebug() {
        /**
         * @botproperty httpclientdebug - If `true`, information about each HTTP request sent by HttpClient is sent to the debug log. Default `false`
         * @botpropertycatsort httpclientdebug 800 900 Debug
         */
        return this.caselessProperties.getPropertyAsBoolean("httpclientdebug", false);
    }

    /**
     * Returns whether websocket pings are written to the debug output
     *
     * @return {@code true} if {@code wspingerdebug} is on
     */
    public boolean wsPingerDebug() {
        /**
         * @botproperty wspingerdebug - If `true`, prints debug messages for active WSPinger instances. Default `false`
         * @botpropertycatsort wspingerdebug 700 900 Debug
         */
        return this.caselessProperties.getPropertyAsBoolean("wspingerdebug", false);
    }

    /**
     * Returns whether EventSub messages are written to the debug output
     *
     * @return {@code true} if {@code eventsubdebug} is on
     */
    public boolean eventSubDebug() {
        /**
         * @botproperty eventsubdebug - If `true`, prints debug messages for EventSub. Default `false`
         * @botpropertycatsort eventsubdebug 750 900 Debug
         */
        return this.caselessProperties.getPropertyAsBoolean("eventsubdebug", false);
    }

    /**
     * Returns whether Helix requests are written to the debug log
     *
     * @return {@code true} if {@code helixdebug} is on
     */
    public boolean helixDebug() {
        /**
         * @botproperty helixdebug - If `true`, debugging info for Twitch Helix API requests are sent to the debug log. Default `false`
         * @botpropertycatsort helixdebug 100 900 Debug
         */
        return this.caselessProperties.getPropertyAsBoolean("helixdebug", false);
    }

    /**
     * Returns whether the raw chat commands are written to the debug log
     *
     * @return {@code true} if {@code ircdebug} is on
     */
    public boolean ircDebug() {
        /**
         * @botproperty ircdebug - If `true`, raw inbound and outbound IRC commands (except PASS) are sent to the debug log. Default `false`
         * @botpropertycatsort ircdebug 60 900 Debug
         */
        return this.caselessProperties.getPropertyAsBoolean("ircdebug", false);
    }

    /**
     * Returns whether the path validator writes to the debug log
     *
     * @return {@code true} if {@code pathvalidatedebug} is on
     */
    public boolean pathValidateDebug() {
        /**
         * @botproperty pathvalidatedebug - If `true`, prints debug information for the path validator to the debug log. Default `false`
         * @botpropertycatsort pathvalidatedebug 900 900 Debug
         */
        return this.caselessProperties.getPropertyAsBoolean("pathvalidatedebug", false);
    }
}
