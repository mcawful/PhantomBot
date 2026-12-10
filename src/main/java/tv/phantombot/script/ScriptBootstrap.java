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

import java.io.File;
import java.io.IOException;
import java.util.Map;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import tv.phantombot.app.RuntimeFlags;
import tv.phantombot.app.StopCoordinator;
import tv.phantombot.app.StopCoordinator.Step;
import tv.phantombot.script.ScriptGlobals.Phase;
import tv.phantombot.twitch.auth.TwitchValidate;
import tv.phantombot.twitch.cache.TwitchCache;
import tv.phantombot.twitch.cache.ViewerCache;

/**
 * Gives the scripts their globals, loads {@code init.js}, which loads the other scripts, and stops the scripts when the
 * bot stops
 *
 * @author mcawful
 */
@Component
public final class ScriptBootstrap {

    private final ObjectProvider<ScriptApi> scriptApiProvider;
    private final ScriptGlobals scriptGlobals;
    private final ScriptManager scriptManager;
    private final StopCoordinator stopCoordinator;
    private final ObjectProvider<TwitchCache> twitchCacheProvider;
    private final ObjectProvider<TwitchValidate> twitchValidateProvider;
    private final ObjectProvider<ViewerCache> viewerCacheProvider;

    /**
     * Constructor; registers the step that stops the scripts
     *
     * @param scriptApiProvider provides the {@link ScriptApi}
     * @param scriptGlobals the {@link ScriptGlobals}
     * @param scriptManager the {@link ScriptManager}
     * @param stopCoordinator the {@link StopCoordinator}
     * @param twitchCacheProvider provides the {@link TwitchCache}
     * @param twitchValidateProvider provides the {@link TwitchValidate}
     * @param viewerCacheProvider provides the {@link ViewerCache}
     */
    ScriptBootstrap(ObjectProvider<ScriptApi> scriptApiProvider, ScriptGlobals scriptGlobals, ScriptManager scriptManager,
            StopCoordinator stopCoordinator, ObjectProvider<TwitchCache> twitchCacheProvider,
            ObjectProvider<TwitchValidate> twitchValidateProvider, ObjectProvider<ViewerCache> viewerCacheProvider) {
        this.scriptApiProvider = scriptApiProvider;
        this.scriptGlobals = scriptGlobals;
        this.scriptManager = scriptManager;
        this.stopCoordinator = stopCoordinator;
        this.twitchCacheProvider = twitchCacheProvider;
        this.twitchValidateProvider = twitchValidateProvider;
        this.viewerCacheProvider = viewerCacheProvider;

        stopCoordinator.register(Step.SCRIPTS, () -> {
            tv.phantombot.console.out.println("Terminating all script modules...");
            tv.phantombot.console.debug.println("Kill scripts");
            Map<String, Script> scripts = this.scriptManager.getScripts();
            scripts.entrySet().forEach((script) -> {
                script.getValue().kill();
            });
        });
    }

    /**
     * Gives the scripts their globals and loads {@code init.js}, if the chat token is valid
     */
    public void start() {
        if (!this.twitchValidateProvider.getObject().isChatValid()) {
            tv.phantombot.console.debug.println("Bot OAuth not set");
            return;
        }
        tv.phantombot.console.debug.println("Init globals");
        this.scriptGlobals.expose(Phase.START);
        this.viewerCacheProvider.getObject().start();
        TwitchCache twitchCache = this.twitchCacheProvider.getObject();
        twitchCache.start();
        this.stopCoordinator.register(Step.TWITCH_CACHE, () -> {
            tv.phantombot.console.out.println("Terminating the Twitch status cache...");
            tv.phantombot.console.debug.println("Kill TwitchCache");
            twitchCache.kill();
        });

        /* And finally try to load init, that will then load the scripts */
        try {
            RhinoRuntime.init(RuntimeFlags.isRhinoDebugger(), this.scriptApiProvider.getObject());
            tv.phantombot.console.debug.println("Load init.js");
            this.scriptManager.loadScript(new File("./scripts/init.js"), "init.js");
        } catch (IOException ex) {
            tv.phantombot.console.err.printStackTrace(ex);
        }
    }
}
