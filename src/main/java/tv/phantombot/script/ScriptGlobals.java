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

import java.security.SecureRandom;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import tv.phantombot.app.BotInfo;
import tv.phantombot.config.ConfigurationManager;
import tv.phantombot.console.Logger;
import tv.phantombot.datastore.DataStore;
import tv.phantombot.datastore2.Datastore2;
import tv.phantombot.discord.DiscordAPI;
import tv.phantombot.event.EventBus;
import tv.phantombot.integrations.social.SocialPlatformRegistry;
import tv.phantombot.integrations.streamlabs.StreamLabsAPI;
import tv.phantombot.integrations.youtube.YouTubeAPIv3;
import tv.phantombot.twitch.BotIdentity;
import tv.phantombot.twitch.TwitchSettings;
import tv.phantombot.twitch.auth.TwitchValidate;
import tv.phantombot.twitch.cache.FollowersCache;
import tv.phantombot.twitch.cache.TwitchCache;
import tv.phantombot.twitch.cache.TwitchTeamsCache;
import tv.phantombot.twitch.cache.ViewerCache;
import tv.phantombot.twitch.emotes.EmotesCache;
import tv.phantombot.twitch.eventsub.EventSub;
import tv.phantombot.twitch.helix.Helix;
import tv.phantombot.twitch.helix.TwitchAPIv5;
import tv.phantombot.twitch.tmi.ChatConnectionService;
import tv.phantombot.web.WebEndpoints;
import tv.phantombot.web.overlay.WsAlertsPollsHandler;
import tv.phantombot.web.panel.WsPanelHandler;
import tv.phantombot.web.ytplayer.WsYTHandler;

/**
 * The Java objects and values the scripts get as {@code $} globals: their names, when each is given, and where it comes from
 *
 * @author mcawful
 */
@Component
public final class ScriptGlobals {

    /**
     * When a global is given to the scripts
     */
    public enum Phase {
        /**
         * When the scripts start, before {@code init.js} loads
         */
        START,
        /**
         * When the bot first joins its channel
         */
        JOIN
    }

    /**
     * A global given to the scripts
     *
     * @param name the name after {@code $.}
     * @param phase when it is given
     * @param type the class of the object, or {@link String} or {@link Boolean} for a value
     * @param mayBeNull {@code true} if it may be {@code null}
     */
    public record Global(String name, Phase phase, Class<?> type, boolean mayBeNull) {

        /**
         * Indicates if this is a value, which the scripts get as it was when it was given, rather than an object
         *
         * @return {@code true} for a value
         */
        public boolean isValue() {
            return this.type == String.class || this.type == Boolean.class;
        }
    }

    /**
     * Every global, in the order it is given
     */
    public static final List<Global> GLOBALS = List.of(
            new Global("inidb", Phase.START, DataStore.class, false),
            new Global("datastore", Phase.START, Datastore2.class, false),
            new Global("twitch", Phase.START, TwitchAPIv5.class, false),
            new Global("helix", Phase.START, Helix.class, false),
            new Global("botName", Phase.START, String.class, true),
            new Global("channelName", Phase.START, String.class, true),
            new Global("ownerName", Phase.START, String.class, true),
            new Global("ytplayer", Phase.START, WsYTHandler.class, true),
            new Global("panelsocketserver", Phase.START, WsPanelHandler.class, true),
            new Global("alertspollssocket", Phase.START, WsAlertsPollsHandler.class, false),
            new Global("random", Phase.START, SecureRandom.class, false),
            new Global("youtube", Phase.START, YouTubeAPIv3.class, false),
            new Global("twitchCacheReady", Phase.START, Boolean.class, false),
            new Global("isNightly", Phase.START, Boolean.class, false),
            new Global("version", Phase.START, String.class, false),
            new Global("changed", Phase.START, Boolean.class, false),
            new Global("discordAPI", Phase.START, DiscordAPI.class, false),
            new Global("hasDiscordToken", Phase.START, Boolean.class, false),
            new Global("streamLabsAPI", Phase.START, StreamLabsAPI.class, false),
            new Global("twitchcache", Phase.START, TwitchCache.class, false),
            new Global("viewer", Phase.START, ViewerCache.class, false),
            new Global("socialPlatforms", Phase.START, SocialPlatformRegistry.class, false),
            new Global("chat", Phase.START, ChatConnectionService.class, false),
            new Global("eventBus", Phase.START, EventBus.class, false),
            new Global("twitchValidate", Phase.START, TwitchValidate.class, false),
            new Global("logger", Phase.START, Logger.class, false),
            new Global("jsTimers", Phase.START, JSTimers.class, false),
            new Global("twitchteamscache", Phase.JOIN, TwitchTeamsCache.class, false),
            new Global("emotes", Phase.JOIN, EmotesCache.class, false),
            new Global("followers", Phase.JOIN, FollowersCache.class, false),
            new Global("eventSub", Phase.JOIN, EventSub.class, false));

    private final Map<String, Supplier<Object>> values;
    private final SecureRandom random = new SecureRandom();
    private volatile boolean twitchCacheReady = false;

    /**
     * Constructor; the objects from providers are only looked up when {@link #expose(Phase)} gives them to the scripts
     *
     * @param botIdentity the {@link BotIdentity}
     * @param twitchSettings the {@link TwitchSettings}
     * @param chatConnectionService the {@link ChatConnectionService}
     * @param dataStore the {@link DataStore}
     * @param datastore2 the {@link Datastore2}
     * @param discordApiProvider provides the {@link DiscordAPI}; a provider, so the lazy DiscordAPI is not created with this bean
     * @param emotesCache the {@link EmotesCache}
     * @param eventBus the {@link EventBus}
     * @param eventSub the {@link EventSub}
     * @param followersCache the {@link FollowersCache}
     * @param helix the {@link Helix}
     * @param jsTimers the {@link JSTimers}
     * @param logger the {@link Logger}
     * @param socialPlatformRegistry the {@link SocialPlatformRegistry}
     * @param streamLabsApi the {@link StreamLabsAPI}
     * @param twitchApiV5 the {@link TwitchAPIv5}
     * @param twitchCache the {@link TwitchCache}
     * @param twitchTeamsCache the {@link TwitchTeamsCache}
     * @param twitchValidate the {@link TwitchValidate}
     * @param viewerCache the {@link ViewerCache}
     * @param webEndpoints the {@link WebEndpoints}
     * @param youTubeApi the {@link YouTubeAPIv3}
     */
    ScriptGlobals(BotIdentity botIdentity, TwitchSettings twitchSettings, ChatConnectionService chatConnectionService,
            DataStore dataStore, Datastore2 datastore2,
            ObjectProvider<DiscordAPI> discordApiProvider, EmotesCache emotesCache, EventBus eventBus,
            EventSub eventSub, FollowersCache followersCache, Helix helix,
            JSTimers jsTimers, Logger logger, SocialPlatformRegistry socialPlatformRegistry,
            StreamLabsAPI streamLabsApi, TwitchAPIv5 twitchApiV5, TwitchCache twitchCache,
            TwitchTeamsCache twitchTeamsCache, TwitchValidate twitchValidate,
            ViewerCache viewerCache, WebEndpoints webEndpoints, YouTubeAPIv3 youTubeApi) {
        this.values = Map.ofEntries(
                value("inidb", () -> dataStore),
                value("datastore", () -> datastore2),
                value("twitch", () -> twitchApiV5),
                value("helix", () -> helix),
                value("botName", () -> botIdentity.getBotName()),
                value("channelName", () -> botIdentity.getChannelName()),
                value("ownerName", () -> twitchSettings.owner().toLowerCase()),
                value("ytplayer", () -> webEndpoints.ytPlayerOrNull()),
                value("panelsocketserver", () -> webEndpoints.panelSocketOrNull()),
                value("alertspollssocket", () -> webEndpoints.alertsSocketOrNull()),
                value("random", () -> this.random),
                value("youtube", () -> youTubeApi),
                value("twitchCacheReady", () -> this.twitchCacheReady),
                value("isNightly", BotInfo::isNightly),
                value("version", BotInfo::version),
                value("changed", ConfigurationManager::newSetup),
                value("discordAPI", () -> discordApiProvider.getObject()),
                value("hasDiscordToken", () -> botIdentity.hasDiscordToken()),
                value("streamLabsAPI", () -> streamLabsApi),
                value("twitchcache", () -> twitchCache),
                value("viewer", () -> viewerCache),
                value("socialPlatforms", () -> socialPlatformRegistry),
                value("chat", () -> chatConnectionService),
                value("eventBus", () -> eventBus),
                value("twitchValidate", () -> twitchValidate),
                value("logger", () -> logger),
                value("jsTimers", () -> jsTimers),
                value("twitchteamscache", () -> twitchTeamsCache),
                value("emotes", () -> emotesCache),
                value("followers", () -> followersCache),
                value("eventSub", () -> eventSub));

        Set<String> names = GLOBALS.stream().map(Global::name).collect(Collectors.toSet());
        if (!names.equals(this.values.keySet())) {
            throw new IllegalStateException("The script globals and their values differ: " + names + " " + this.values.keySet());
        }
    }

    /**
     * Pairs a global's name with where its value comes from
     *
     * @param name the name
     * @param supplier gives the value
     * @return the pair
     */
    private static Map.Entry<String, Supplier<Object>> value(String name, Supplier<Object> supplier) {
        return Map.entry(name, supplier);
    }

    /**
     * Gives the scripts every global of a phase, in the order of {@link #GLOBALS}; this creates the objects not created yet
     *
     * @param phase the phase
     */
    public void expose(Phase phase) {
        for (Global global : GLOBALS) {
            if (global.phase() == phase) {
                Object value = this.values.get(global.name()).get();
                if (value != null && !global.type().isInstance(value)) {
                    throw new IllegalStateException("The script global " + global.name() + " is a " + value.getClass().getName()
                            + ", not a " + global.type().getName());
                }
                RhinoRuntime.ExposePropertyToScripts(global.name(), value);
            }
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
