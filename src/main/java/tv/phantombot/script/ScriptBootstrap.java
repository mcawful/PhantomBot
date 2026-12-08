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
import java.security.SecureRandom;
import java.util.Map;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import tv.phantombot.app.BotInfo;
import tv.phantombot.app.RuntimeFlags;
import tv.phantombot.app.StopCoordinator;
import tv.phantombot.app.StopCoordinator.Step;
import tv.phantombot.config.CaselessProperties;
import tv.phantombot.config.ConfigurationManager;
import tv.phantombot.datastore.DataStore;
import tv.phantombot.datastore2.Datastore2;
import tv.phantombot.discord.DiscordAPI;
import tv.phantombot.integrations.social.SocialPlatformRegistry;
import tv.phantombot.integrations.streamlabs.StreamLabsAPI;
import tv.phantombot.integrations.youtube.YouTubeAPIv3;
import tv.phantombot.twitch.BotIdentity;
import tv.phantombot.twitch.auth.TwitchValidate;
import tv.phantombot.twitch.cache.TwitchCache;
import tv.phantombot.twitch.cache.UsernameCache;
import tv.phantombot.twitch.cache.ViewerCache;
import tv.phantombot.twitch.helix.Helix;
import tv.phantombot.twitch.helix.TwitchAPIv5;
import tv.phantombot.web.WebEndpoints;

/**
 * Gives the scripts their globals, loads {@code init.js}, which loads the other scripts, and stops the scripts when the
 * bot stops
 *
 * @author mcawful
 */
@Component
public final class ScriptBootstrap {

    private final BotIdentity botIdentity;
    private final CaselessProperties caselessProperties;
    private final ObjectProvider<Datastore2> datastore2Provider;
    private final ObjectProvider<DiscordAPI> discordApiProvider;
    private final ObjectProvider<Helix> helixProvider;
    private final ObjectProvider<SocialPlatformRegistry> socialPlatformRegistryProvider;
    private final StopCoordinator stopCoordinator;
    private final ObjectProvider<StreamLabsAPI> streamLabsApiProvider;
    @SuppressWarnings("removal")
    private final TwitchAPIv5 twitchApiV5;
    private final ObjectProvider<TwitchCache> twitchCacheProvider;
    private final ObjectProvider<TwitchValidate> twitchValidateProvider;
    @SuppressWarnings("removal")
    private final UsernameCache usernameCache;
    private final ObjectProvider<ViewerCache> viewerCacheProvider;
    private final ObjectProvider<WebEndpoints> webEndpointsProvider;
    private final YouTubeAPIv3 youTubeApi;
    /* Load up a new SecureRandom for the scripts to use */
    private final SecureRandom random = new SecureRandom();
    private volatile boolean twitchCacheReady = false;

    /**
     * Constructor; registers the step that stops the scripts
     *
     * @param botIdentity the {@link BotIdentity}
     * @param caselessProperties the {@link CaselessProperties}
     * @param datastore2Provider provides the {@link Datastore2}
     * @param discordApiProvider provides the {@link DiscordAPI}
     * @param helixProvider provides the {@link Helix}
     * @param socialPlatformRegistryProvider provides the {@link SocialPlatformRegistry}
     * @param stopCoordinator the {@link StopCoordinator}
     * @param streamLabsApiProvider provides the {@link StreamLabsAPI}
     * @param twitchApiV5 the {@link TwitchAPIv5}
     * @param twitchCacheProvider provides the {@link TwitchCache}
     * @param twitchValidateProvider provides the {@link TwitchValidate}
     * @param usernameCache the {@link UsernameCache}
     * @param viewerCacheProvider provides the {@link ViewerCache}
     * @param webEndpointsProvider provides the {@link WebEndpoints}
     * @param youTubeApi the {@link YouTubeAPIv3}
     */
    @SuppressWarnings("removal")
    ScriptBootstrap(BotIdentity botIdentity, CaselessProperties caselessProperties, ObjectProvider<Datastore2> datastore2Provider,
            ObjectProvider<DiscordAPI> discordApiProvider, ObjectProvider<Helix> helixProvider,
            ObjectProvider<SocialPlatformRegistry> socialPlatformRegistryProvider, StopCoordinator stopCoordinator,
            ObjectProvider<StreamLabsAPI> streamLabsApiProvider, TwitchAPIv5 twitchApiV5, ObjectProvider<TwitchCache> twitchCacheProvider,
            ObjectProvider<TwitchValidate> twitchValidateProvider, UsernameCache usernameCache, ObjectProvider<ViewerCache> viewerCacheProvider,
            ObjectProvider<WebEndpoints> webEndpointsProvider, YouTubeAPIv3 youTubeApi) {
        this.botIdentity = botIdentity;
        this.caselessProperties = caselessProperties;
        this.datastore2Provider = datastore2Provider;
        this.discordApiProvider = discordApiProvider;
        this.helixProvider = helixProvider;
        this.socialPlatformRegistryProvider = socialPlatformRegistryProvider;
        this.stopCoordinator = stopCoordinator;
        this.streamLabsApiProvider = streamLabsApiProvider;
        this.twitchApiV5 = twitchApiV5;
        this.twitchCacheProvider = twitchCacheProvider;
        this.twitchValidateProvider = twitchValidateProvider;
        this.usernameCache = usernameCache;
        this.viewerCacheProvider = viewerCacheProvider;
        this.webEndpointsProvider = webEndpointsProvider;
        this.youTubeApi = youTubeApi;

        stopCoordinator.register(Step.SCRIPTS, () -> {
            tv.phantombot.console.out.println("Terminating all script modules...");
            tv.phantombot.console.debug.println("Kill scripts");
            Map<String, Script> scripts = ScriptManager.getScripts();
            scripts.entrySet().forEach((script) -> {
                script.getValue().kill();
            });
        });
    }

    /**
     * Gives the scripts their globals and loads {@code init.js}, if the chat token is valid
     */
    @SuppressWarnings({"removal"})
    public void start() {
        if (!this.twitchValidateProvider.getObject().isChatValid()) {
            tv.phantombot.console.debug.println("Bot OAuth not set");
            return;
        }
        /* Export all these to the $. api in the scripts. */
        /**
         * @botproperty owner - The name of the bot owner, who has administrator privileges to the bot
         * @botpropertycatsort owner 40 10 Admin
         * @botpropertyrestart owner
         */
        tv.phantombot.console.debug.println("Init globals");
        RhinoRuntime.ExposePropertyToScripts("inidb", DataStore.instance());
        RhinoRuntime.ExposePropertyToScripts("datastore", this.datastore2Provider.getObject());
        RhinoRuntime.ExposePropertyToScripts("username", this.usernameCache);
        RhinoRuntime.ExposePropertyToScripts("twitch", this.twitchApiV5);
        RhinoRuntime.ExposePropertyToScripts("helix", this.helixProvider.getObject());
        RhinoRuntime.ExposePropertyToScripts("botName", this.botIdentity.getBotName());
        RhinoRuntime.ExposePropertyToScripts("channelName", this.botIdentity.getChannelName());
        RhinoRuntime.ExposePropertyToScripts("ownerName", this.caselessProperties.getProperty("owner", this.botIdentity.getChannelName()).toLowerCase());
        WebEndpoints webEndpoints = this.webEndpointsProvider.getObject();
        RhinoRuntime.ExposePropertyToScripts("ytplayer", webEndpoints.ytPlayerOrNull());
        RhinoRuntime.ExposePropertyToScripts("panelsocketserver", webEndpoints.panelSocketOrNull());
        RhinoRuntime.ExposePropertyToScripts("alertspollssocket", webEndpoints.alertsSocketOrNull());
        RhinoRuntime.ExposePropertyToScripts("random", this.random);
        RhinoRuntime.ExposePropertyToScripts("youtube", this.youTubeApi);
        RhinoRuntime.ExposePropertyToScripts("twitchCacheReady", this.twitchCacheReady);
        RhinoRuntime.ExposePropertyToScripts("isNightly", BotInfo.isNightly());
        RhinoRuntime.ExposePropertyToScripts("isPrerelease", BotInfo.isPrerelease());
        RhinoRuntime.ExposePropertyToScripts("version", BotInfo.version());
        RhinoRuntime.ExposePropertyToScripts("changed", ConfigurationManager.newSetup());
        RhinoRuntime.ExposePropertyToScripts("discordAPI", this.discordApiProvider.getObject());
        RhinoRuntime.ExposePropertyToScripts("hasDiscordToken", this.botIdentity.hasDiscordToken());
        RhinoRuntime.ExposePropertyToScripts("streamLabsAPI", this.streamLabsApiProvider.getObject());
        TwitchCache twitchCache = this.twitchCacheProvider.getObject();
        this.stopCoordinator.register(Step.TWITCH_CACHE, () -> {
            tv.phantombot.console.out.println("Terminating the Twitch status cache...");
            tv.phantombot.console.debug.println("Kill TwitchCache");
            twitchCache.kill();
        });
        RhinoRuntime.ExposePropertyToScripts("twitchcache", twitchCache);
        RhinoRuntime.ExposePropertyToScripts("viewer", this.viewerCacheProvider.getObject());
        RhinoRuntime.ExposePropertyToScripts("socialPlatforms", this.socialPlatformRegistryProvider.getObject());

        /* And finally try to load init, that will then load the scripts */
        try {
            RhinoRuntime.init(RuntimeFlags.isRhinoDebugger());
            tv.phantombot.console.debug.println("Load init.js");
            ScriptManager.loadScript(new File("./scripts/init.js"), "init.js");
        } catch (IOException ex) {
            tv.phantombot.console.err.printStackTrace(ex);
        }
    }

    /**
     * Indicates if the Twitch status cache has its first data
     *
     * @return {@code true} once {@link TwitchCache} has called {@link #setTwitchCacheReady(boolean)}
     */
    public boolean isTwitchCacheReady() {
        return this.twitchCacheReady;
    }

    /**
     * Sets whether the Twitch status cache has its first data, and tells the scripts
     *
     * @param twitchCacheReady {@code true} if it has
     */
    public void setTwitchCacheReady(boolean twitchCacheReady) {
        this.twitchCacheReady = twitchCacheReady;
        RhinoRuntime.ExposePropertyToScripts("twitchCacheReady", this.twitchCacheReady);
    }
}
