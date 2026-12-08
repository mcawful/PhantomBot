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
package tv.phantombot.script;

import org.springframework.stereotype.Component;

import tv.phantombot.config.CaselessProperties;

/**
 * The script settings from {@code botlogin.txt}
 * <p>
 * Each value is read again at each call. {@code reloadscripts}, {@code silentscriptsload} and {@code rhinodebugger} are applied at startup,
 * through {@link tv.phantombot.app.RuntimeFlags}
 *
 * @author mcawful
 */
@Component
public final class ScriptSettings {

    private final CaselessProperties caselessProperties;

    /**
     * Constructor
     *
     * @param caselessProperties the bot's settings
     */
    public ScriptSettings(CaselessProperties caselessProperties) {
        this.caselessProperties = caselessProperties;
    }

    /**
     * Returns whether scripts changed while the bot runs are loaded again
     *
     * @return {@code true} if {@code reloadscripts} is on
     */
    public boolean reloadScripts() {
        /**
         * @botproperty reloadscripts - If `true`, scripts which are changed while the bot is running will be reloaded. Default `false`
         * @botpropertycatsort reloadscripts 150 50 Misc
         * @botpropertyrestart reloadscripts
         */
        return this.caselessProperties.getPropertyAsBoolean("reloadscripts", false);
    }

    /**
     * Returns whether the script loading messages are left out at startup
     *
     * @return {@code true} if {@code silentscriptsload} is on
     */
    public boolean silentScriptsLoad() {
        /**
         * @botproperty silentscriptsload - If `true`, the script loading messages during startup are suppressed. Default `false`
         * @botpropertycatsort silentscriptsload 200 50 Misc
         * @botpropertyrestart silentscriptsload
         */
        return this.caselessProperties.getPropertyAsBoolean("silentscriptsload", false);
    }

    /**
     * Returns whether the Rhino debugger is opened
     *
     * @return {@code true} if {@code rhinodebugger} is on
     */
    public boolean rhinoDebugger() {
        /**
         * @botproperty rhinodebugger - If `true`, enables the Rhino debugger console. Default `false`
         * @botpropertycatsort rhinodebugger 1000 900 Debug
         * @botpropertyrestart rhinodebugger
         */
        return this.caselessProperties.getPropertyAsBoolean("rhinodebugger", false);
    }

    /**
     * Returns whether Rhino interprets the scripts instead of compiling them
     *
     * @return {@code true} if {@code rhinointerpretmode} is on
     */
    public boolean rhinoInterpretMode() {
        /**
         * @botproperty rhinointerpretmode - If `true`, Rhino will be running in interpret mode and won't compile ByteCode on the fly. Interpret mode is slower but can lead to reduced memory usage. Default `false`
         * @botpropertycatsort rhinointerpretmode 10 50 Misc
         * @botpropertyrestart rhinointerpretmode
         */
        return this.caselessProperties.getPropertyAsBoolean("rhinointerpretmode", false);
    }
}
