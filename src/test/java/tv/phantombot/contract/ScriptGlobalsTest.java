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
package tv.phantombot.contract;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.security.SecureRandom;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

import tv.phantombot.datastore.DataStore;
import tv.phantombot.datastore2.Datastore2;
import tv.phantombot.integrations.social.SocialPlatformRegistry;
import tv.phantombot.integrations.streamlabs.StreamLabsAPI;
import tv.phantombot.integrations.youtube.YouTubeAPIv3;
import tv.phantombot.twitch.cache.ViewerCache;
import tv.phantombot.twitch.helix.TwitchAPIv5;

import tv.phantombot.discord.DiscordAPI;
import tv.phantombot.script.Script;
import tv.phantombot.script.ScriptApi;
import tv.phantombot.twitch.cache.FollowersCache;
import tv.phantombot.twitch.cache.TwitchCache;
import tv.phantombot.twitch.cache.TwitchTeamsCache;
import tv.phantombot.twitch.cache.UsernameCache;
import tv.phantombot.twitch.cache.ViewerListCache;
import tv.phantombot.twitch.emotes.EmotesCache;
import tv.phantombot.twitch.helix.Helix;
import tv.phantombot.web.overlay.WsAlertsPollsHandler;
import tv.phantombot.web.panel.WsPanelHandler;
import tv.phantombot.web.ytplayer.WsYTHandler;

/**
 * Checks the Java objects the bot gives the scripts as {@code $} globals, {@code $api} and {@code $script}: the names stay the same,
 * and every member the shipped scripts read on them exists
 *
 * @author mcawful
 */
@SuppressWarnings("removal")
class ScriptGlobalsTest {

    /**
     * The {@code $} globals that hold a Java object, with its class
     */
    private static final Map<String, Class<?>> OBJECTS = new TreeMap<>(Map.ofEntries(
            Map.entry("inidb", DataStore.class),
            Map.entry("datastore", Datastore2.class),
            Map.entry("username", UsernameCache.class),
            Map.entry("twitch", TwitchAPIv5.class),
            Map.entry("helix", Helix.class),
            Map.entry("ytplayer", WsYTHandler.class),
            Map.entry("panelsocketserver", WsPanelHandler.class),
            Map.entry("alertspollssocket", WsAlertsPollsHandler.class),
            Map.entry("random", SecureRandom.class),
            Map.entry("youtube", YouTubeAPIv3.class),
            Map.entry("discordAPI", DiscordAPI.class),
            Map.entry("streamLabsAPI", StreamLabsAPI.class),
            Map.entry("twitchcache", TwitchCache.class),
            Map.entry("viewer", ViewerCache.class),
            Map.entry("socialPlatforms", SocialPlatformRegistry.class),
            Map.entry("twitchteamscache", TwitchTeamsCache.class),
            Map.entry("emotes", EmotesCache.class),
            Map.entry("followers", FollowersCache.class),
            Map.entry("usernameCache", ViewerListCache.class)));

    /**
     * The {@code $} globals that hold a text or a boolean
     */
    private static final Set<String> VALUES = Set.of("botName", "channelName", "ownerName", "twitchCacheReady", "isNightly",
            "isPrerelease", "version", "changed", "hasDiscordToken");

    /**
     * The other Java objects scripts reach by name
     */
    private static final Map<String, Class<?>> SCOPE_OBJECTS = Map.of("$api", ScriptApi.class, "$script", Script.class);

    /**
     * A global exposed to the scripts in the Java sources
     */
    private static final Pattern EXPOSE = Pattern.compile("ExposePropertyToScripts\\(\\s*\"(\\w+)\"");

    /**
     * The bot exposes exactly the expected {@code $} globals
     */
    @Test
    void theBotExposesTheExpectedGlobals() {
        Set<String> exposed = new TreeSet<>();
        for (String source : ScriptSources.javaSources()) {
            Matcher m = EXPOSE.matcher(source);
            while (m.find()) {
                exposed.add(m.group(1));
            }
        }
        Set<String> expected = new TreeSet<>(OBJECTS.keySet());
        expected.addAll(VALUES);
        assertEquals(expected, exposed, "The $ globals given to the scripts changed");
    }

    /**
     * Every member the shipped scripts read on a Java global exists on its class
     */
    @Test
    void scriptsOnlyReadMembersThatExist() {
        Map<String, Class<?>> objects = new TreeMap<>();
        OBJECTS.forEach((name, type) -> objects.put("$." + name, type));
        objects.putAll(SCOPE_OBJECTS);
        Pattern read = Pattern.compile("(?<![\\w$.])(" + String.join("|", objects.keySet().stream().map(Pattern::quote).toList())
                + ")\\s*\\.\\s*([A-Za-z_$][\\w$]*)(?![\\w$])");
        Set<String> failures = new TreeSet<>();
        int reads = 0;
        for (ScriptSources.Script script : ScriptSources.scripts()) {
            Matcher m = read.matcher(script.code());
            while (m.find()) {
                Class<?> type = objects.get(m.group(1));
                reads++;
                if (!ScriptSources.hasMember(type, m.group(2), false)) {
                    failures.add(script.at(m.start()) + " " + m.group(1) + "." + m.group(2) + ": no member on " + type.getName());
                }
            }
        }
        assertTrue(reads > 500, "Expected more than 500 reads of Java globals in the scripts, found " + reads);
        assertTrue(failures.isEmpty(), "Scripts read members that do not exist:\n" + String.join("\n", failures));
    }
}
