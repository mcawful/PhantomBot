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

import tv.phantombot.config.CaselessProperties;
import tv.phantombot.config.ConfigurationManager;

/**
 * The debug and script settings the bot reads once at startup, before Spring starts
 * <p>
 * The console output classes and the script runtime read them from any thread, so they are kept here rather than in a bean
 *
 * @author mcawful
 */
public final class RuntimeFlags {

    private static volatile boolean reloadScripts = false;
    private static volatile boolean silentScriptsLoad = false;
    private static volatile boolean debugging = false;
    private static volatile boolean debuggingLogOnly = false;
    private static volatile boolean rhinoDebugger = false;

    private RuntimeFlags() {
    }

    /**
     * Reads the flags from the properties loaded at startup, and prints the ones that are on
     *
     * @param startProperties the properties loaded from {@code botlogin.txt}
     */
    public static void load(CaselessProperties startProperties) {
        /* Check to enable debug mode */
        /**
         * @botproperty debugon - If `true`, enables debug output. Default `false`
         * @botpropertytype debugon Boolean
         * @botpropertycatsort debugon 10 900 Debug
         * @botpropertyrestart debugon
         */
        setDebugging(ConfigurationManager.getBoolean(startProperties, ConfigurationManager.PROP_DEBUGON, false));
        /* Check to enable debug to File */
        /**
         * @botproperty debuglog - If `true`, debug output is sent to log only, not the console. Default `false`
         * @botpropertytype debuglog Boolean
         * @botpropertycatsort debuglog 20 900 Debug
         * @botpropertyrestart debuglog
         */
        if (ConfigurationManager.getBoolean(startProperties, ConfigurationManager.PROP_DEBUGLOG, false)) {
            setDebuggingLogOnly(true);
        }
        /* Check to enable Script Reloading */
        /**
         * @botproperty reloadscripts - If `true`, scripts which are changed while the bot is running will be reloaded. Default `false`
         * @botpropertytype reloadscripts Boolean
         * @botpropertycatsort reloadscripts 150 50 Misc
         * @botpropertyrestart reloadscripts
         */
        reloadScripts = ConfigurationManager.getBoolean(startProperties, ConfigurationManager.PROP_RELOADSCRIPTS, false);
        if (reloadScripts) {
            tv.phantombot.console.out.println("Enabling Script Reloading");
        }
        /* Check to silence the loading of scripts at startup. */
        /**
         * @botproperty silentscriptsload - If `true`, the script loading messages during startup are suppressed. Default `false`
         * @botpropertytype silentscriptsload Boolean
         * @botpropertycatsort silentscriptsload 200 50 Misc
         * @botpropertyrestart silentscriptsload
         */
        silentScriptsLoad = ConfigurationManager.getBoolean(startProperties, ConfigurationManager.PROP_SILENTSCRIPTSLOAD, false);
        if (silentScriptsLoad) {
            tv.phantombot.console.out.println("Enabling Silent Script Load");
        }
        /* Check to enable Rhino Debugger */
        /**
         * @botproperty rhinodebugger - If `true`, enables the Rhino debugger console. Default `false`
         * @botpropertytype rhinodebugger Boolean
         * @botpropertycatsort rhinodebugger 1000 900 Debug
         * @botpropertyrestart rhinodebugger
         */
        rhinoDebugger = ConfigurationManager.getBoolean(startProperties, ConfigurationManager.PROP_RHINODEBUGGER, false);
        if (rhinoDebugger) {
            tv.phantombot.console.out.println("Rhino Debugger will be launched if system supports it.");
        }
    }

    /**
     * Turns debug output on or off from the {@code debugon} setting, without a message; debug output stays on while it is sent to
     * the log only
     *
     * @param debugon the {@code debugon} setting
     */
    public static void applyDebugOn(boolean debugon) {
        debugging = debugon || debuggingLogOnly;
    }

    /**
     * Turns debug output on or off
     *
     * @param debug {@code true} to turn it on
     */
    public static void setDebugging(boolean debug) {
        if (debug) {
            tv.phantombot.console.out.println("Debug Mode Enabled");
        }

        debugging = debug;
    }

    /**
     * Turns debug output sent to the log only on or off; it also turns debug output on or off
     *
     * @param debug {@code true} to turn it on
     */
    public static void setDebuggingLogOnly(boolean debug) {
        if (debug) {
            tv.phantombot.console.out.println("Debug Log Only Mode Enabled");
        }

        debugging = debug;
        debuggingLogOnly = debug;
    }

    /**
     * Indicates if changed scripts are reloaded while the bot runs
     *
     * @return {@code true} if {@code reloadscripts} is on
     */
    public static boolean isReloadScripts() {
        return reloadScripts;
    }

    /**
     * Indicates if the script loading messages are left out at startup
     *
     * @return {@code true} if {@code silentscriptsload} is on
     */
    public static boolean isSilentScriptsLoad() {
        return silentScriptsLoad;
    }

    /**
     * Indicates if debug output is on
     *
     * @return {@code true} if debug output is on
     */
    public static boolean isDebugging() {
        return debugging;
    }

    /**
     * Indicates if debug output goes to the log only, not the console
     *
     * @return {@code true} if debug output goes to the log only
     */
    public static boolean isDebuggingLogOnly() {
        return debuggingLogOnly;
    }

    /**
     * Indicates if the Rhino debugger is launched
     *
     * @return {@code true} if {@code rhinodebugger} is on
     */
    public static boolean isRhinoDebugger() {
        return rhinoDebugger;
    }
}
