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
package tv.phantombot.web.ytplayer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicReference;

import org.json.JSONException;
import org.json.JSONObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.scheduling.TaskScheduler;

import io.netty.handler.codec.http.websocketx.WebSocketCloseStatus;
import tv.phantombot.app.StopCoordinator;
import tv.phantombot.config.CaselessProperties;
import tv.phantombot.event.Event;
import tv.phantombot.event.EventBus;
import tv.phantombot.event.command.CommandEvent;
import tv.phantombot.event.ytplayer.YTPlayerConnectEvent;
import tv.phantombot.event.ytplayer.YTPlayerCurrentIdEvent;
import tv.phantombot.event.ytplayer.YTPlayerDeleteCurrentEvent;
import tv.phantombot.event.ytplayer.YTPlayerDeletePlaylistByIDEvent;
import tv.phantombot.event.ytplayer.YTPlayerDeleteSREvent;
import tv.phantombot.event.ytplayer.YTPlayerDisconnectEvent;
import tv.phantombot.event.ytplayer.YTPlayerLoadPlaylistEvent;
import tv.phantombot.event.ytplayer.YTPlayerRandomizeEvent;
import tv.phantombot.event.ytplayer.YTPlayerRequestCurrentSongEvent;
import tv.phantombot.event.ytplayer.YTPlayerRequestPlaylistEvent;
import tv.phantombot.event.ytplayer.YTPlayerRequestSonglistEvent;
import tv.phantombot.event.ytplayer.YTPlayerSkipSongEvent;
import tv.phantombot.event.ytplayer.YTPlayerSongRequestEvent;
import tv.phantombot.event.ytplayer.YTPlayerStateEvent;
import tv.phantombot.event.ytplayer.YTPlayerStealSongEvent;
import tv.phantombot.event.ytplayer.YTPlayerVolumeEvent;
import tv.phantombot.integrations.IntegrationSettings;
import tv.phantombot.twitch.BotIdentity;
import tv.phantombot.web.data.DatabaseQueryService;
import tv.phantombot.web.security.CredentialsService;
import tv.phantombot.web.security.WsSharedRWTokenAuthenticationHandler;
import tv.phantombot.web.server.WebHandlerRegistry;
import tv.phantombot.web.server.WsSession;
import tv.phantombot.web.server.WsSessionRegistry;

/**
 * Checks the Song Requests player protocol of {@link WsYTHandler}: who becomes the player, the takeover of a second player page, the
 * player's status and commands, the requests any player page may send, the frames sent to the player and the ping
 *
 * @author mcawful
 */
class YouTubePlayerTest {

    /**
     * A player page's connection, with its attributes, the frames sent to it and how it was closed
     */
    private static final class Page {

        final Map<String, Object> attributes = new HashMap<>();
        final List<String> sent = new ArrayList<>();
        final AtomicReference<WebSocketCloseStatus> closed = new AtomicReference<>();
        final WsSession session = mock(WsSession.class);

        @SuppressWarnings("unchecked")
        Page(boolean readOnly) {
            this.attributes.put(WsSharedRWTokenAuthenticationHandler.ATTR_IS_READ_ONLY, readOnly);
            when(this.session.getAttribute(anyString())).thenAnswer(call -> this.attributes.get((String) call.getArgument(0)));
            doAnswer(call -> this.attributes.put(call.getArgument(0), call.getArgument(1))).when(this.session).setAttribute(anyString(), any());
            when(this.session.setAttributeIfAbsent(anyString(), any())).thenAnswer(call -> this.attributes.putIfAbsent(call.getArgument(0),
                    call.getArgument(1)));
            doAnswer(call -> this.sent.add(call.getArgument(0))).when(this.session).send(any());
            doAnswer(call -> {
                this.closed.set(call.getArgument(0));
                return null;
            }).when(this.session).close(any(WebSocketCloseStatus.class));
        }

        JSONObject last() {
            return new JSONObject(this.sent.get(this.sent.size() - 1));
        }
    }

    private final List<Event> events = new ArrayList<>();
    private final List<String> broadcast = new ArrayList<>();
    private final List<WsSession> open = new ArrayList<>();
    private final AtomicReference<Runnable> ping = new AtomicReference<>();
    private final ScheduledFuture<?> future = mock(ScheduledFuture.class);
    private CaselessProperties properties;
    private TaskScheduler scheduler;
    private StopCoordinator stopCoordinator;
    private DatabaseQueryService database;
    private WsYTHandler player;

    @BeforeEach
    void createPlayer() {
        BotIdentity botIdentity = mock(BotIdentity.class);
        when(botIdentity.getBotName()).thenReturn("itbot");
        this.properties = mock(CaselessProperties.class);
        when(this.properties.getProperty("youtubekey", "")).thenReturn("itkey");
        EventBus bus = mock(EventBus.class);
        doAnswer(call -> this.events.add(call.getArgument(0))).when(bus).postAsync(any());
        this.scheduler = mock(TaskScheduler.class);
        when(this.scheduler.scheduleAtFixedRate(any(Runnable.class), any(Instant.class), any(Duration.class))).thenAnswer(call -> {
            Instant start = call.getArgument(1);
            assertTrue(Math.abs(Duration.between(Instant.now().plusSeconds(3), start).toMillis()) < 1000, start.toString());
            assertEquals(Duration.ofSeconds(3), call.getArgument(2));
            this.ping.set(call.getArgument(0));
            return this.future;
        });
        this.stopCoordinator = mock(StopCoordinator.class);

        WsSessionRegistry sessions = mock(WsSessionRegistry.class);
        when(sessions.getSessions("/ws/ytplayer")).thenAnswer(call -> List.copyOf(this.open));
        doAnswer(call -> this.broadcast.add(call.getArgument(1))).when(sessions).broadcast(eq("/ws/ytplayer"), any(), eq(true));
        this.database = mock(DatabaseQueryService.class);
        this.player = new WsYTHandler(mock(CredentialsService.class), mock(WebHandlerRegistry.class), new YouTubePlayerService(sessions, this.database,
                new IntegrationSettings(this.properties), bus, botIdentity, this.scheduler, this.stopCoordinator));
    }

    private Page page(boolean readOnly) {
        Page page = new Page(readOnly);
        this.open.add(page.session);
        return page;
    }

    private void frame(Page page, JSONObject frame) {
        this.player.handleFrame(page.session, frame.toString());
    }

    private Page connectPlayer() {
        Page page = this.page(false);
        this.frame(page, new JSONObject().put("status", new JSONObject().put("ready", true)));
        this.events.clear();
        return page;
    }

    /**
     * The first read/write page gets the key check and becomes the player; its frame is then handled
     */
    @Test
    void connectsThePlayer() {
        Page page = this.page(false);
        this.frame(page, new JSONObject().put("status", new JSONObject().put("ready", true)));
        JSONObject check = page.last();
        assertEquals(1, page.sent.size());
        assertEquals(true, check.getBoolean("ytkeycheck"));
        assertTrue(check.getString("k").matches("[A-Za-z0-9]{12}"), check.toString());
        assertEquals(Boolean.TRUE, page.attributes.get("isPlayer"));
        assertInstanceOf(YTPlayerConnectEvent.class, this.events.get(0));
        assertEquals(YTPlayerStateEvent.class, this.events.get(1).getClass());
        assertEquals(-2, this.player.getPlayerState());

        this.player.onClose(page.session);
        assertInstanceOf(YTPlayerDisconnectEvent.class, this.events.get(2));
    }

    /**
     * Without a YouTube key the page is told so and does not become the player
     */
    @Test
    void refusesThePlayerWithoutAKey() {
        when(this.properties.getProperty("youtubekey", "")).thenReturn("");
        Page page = this.page(false);
        this.frame(page, new JSONObject().put("status", new JSONObject().put("ready", true)));
        assertEquals(false, page.last().getBoolean("ytkeycheck"));
        assertEquals(Boolean.FALSE, page.attributes.get("isPlayer"));
        assertEquals(List.of(), this.events);
        assertEquals(-10, this.player.getPlayerState());
        this.player.onClose(page.session);
        assertEquals(List.of(), this.events);
    }

    /**
     * A read-only page gets nothing while no player is connected
     */
    @Test
    void ignoresReadOnlyPagesWithoutAPlayer() {
        Page page = this.page(true);
        this.frame(page, new JSONObject().put("query", "songlist"));
        this.frame(page, new JSONObject().put("dbquery", true).put("query_id", "q").put("table", "ytSettings"));
        assertEquals(List.of(), page.sent);
        assertEquals(List.of(), this.events);
    }

    /**
     * A second read/write page is sent away, unless it sends the key of the current player, which then takes over
     */
    @Test
    void handlesASecondPlayerPage() {
        Page first = this.page(false);
        this.frame(first, new JSONObject().put("pong", true));
        String k = first.last().getString("k");

        Page second = this.page(false);
        this.frame(second, new JSONObject().put("authenticate", "x").put("k", "wrong"));
        assertEquals(List.of("{\"secondconnection\":true}"), second.sent);
        assertEquals(WebSocketCloseStatus.NORMAL_CLOSURE, second.closed.get());
        this.open.remove(second.session);

        Page third = this.page(false);
        this.frame(third, new JSONObject().put("authenticate", "x").put("k", k));
        assertEquals(WebSocketCloseStatus.POLICY_VIOLATION, first.closed.get());
        assertEquals(List.of("{\"ping\":\"ping\"}"), third.sent);
        this.player.onClose(first.session);
        this.open.remove(first.session);

        this.frame(third, new JSONObject().put("pong", true));
        assertEquals(true, third.last().getBoolean("ytkeycheck"));
        assertEquals(Boolean.TRUE, third.attributes.get("isPlayer"));
    }

    /**
     * A second read/write page that sends text that is not JSON gets the parse error, which closes the connection
     */
    @Test
    void throwsOnTextThatIsNotJson() {
        this.connectPlayer();
        Page second = this.page(false);
        assertThrows(JSONException.class, () -> this.player.handleFrame(second.session, "not json"));
        Page player = this.page(false);
        this.open.clear();
        this.player.handleFrame(player.session, null);
        assertEquals(List.of(), player.sent);
    }

    /**
     * The player's status frames: state, ready, paused, current song, volume and errors
     */
    @Test
    void handlesThePlayerStatus() {
        Page page = this.connectPlayer();
        this.frame(page, new JSONObject().put("status", new JSONObject().put("state", 1)));
        assertEquals(1, this.player.getPlayerState());
        assertEquals(1, ((YTPlayerStateEvent) this.events.get(0)).getStateId());
        this.frame(page, new JSONObject().put("status", new JSONObject().put("state", 200)));
        assertEquals(1, this.player.getPlayerState());
        this.frame(page, new JSONObject().put("status", new JSONObject().put("readypause", true)));
        assertEquals(-3, this.player.getPlayerState());
        this.frame(page, new JSONObject().put("status", new JSONObject().put("currentid", "abc")));
        assertEquals("abc", ((YTPlayerCurrentIdEvent) this.events.get(3)).getId());
        this.frame(page, new JSONObject().put("status", new JSONObject().put("volume", 42)));
        assertEquals(42, this.player.getVolume());
        assertEquals(42, ((YTPlayerVolumeEvent) this.events.get(4)).getVolume());
        this.frame(page, new JSONObject().put("status", new JSONObject().put("errorcode", 150)));
        assertInstanceOf(YTPlayerSkipSongEvent.class, this.events.get(5));
        assertEquals(6, this.events.size());
    }

    /**
     * The player's commands, and that only the player may send them
     */
    @Test
    void handlesThePlayerCommands() {
        Page page = this.connectPlayer();
        for (String command : List.of("togglerandom", "skipsong", "stealsong", "deletecurrent", "nosuchcommand")) {
            this.frame(page, new JSONObject().put("command", command));
        }
        this.frame(page, new JSONObject().put("command", "stealsong").put("youTubeID", "yt1").put("requester", "viewer"));
        this.frame(page, new JSONObject().put("command", "songrequest").put("search", "a song"));
        this.frame(page, new JSONObject().put("command", "songrequest"));
        this.frame(page, new JSONObject().put("command", "loadpl").put("playlist", "list"));
        this.frame(page, new JSONObject().put("deletesr", "sr1"));
        this.frame(page, new JSONObject().put("deletepl", "pl1"));
        assertEquals(List.of(YTPlayerRandomizeEvent.class, YTPlayerSkipSongEvent.class, YTPlayerStealSongEvent.class, YTPlayerDeleteCurrentEvent.class,
                YTPlayerStealSongEvent.class, YTPlayerSongRequestEvent.class, YTPlayerLoadPlaylistEvent.class, YTPlayerDeleteSREvent.class,
                YTPlayerDeletePlaylistByIDEvent.class), this.events.stream().map(Object::getClass).toList());
        assertEquals("yt1 viewer", ((YTPlayerStealSongEvent) this.events.get(4)).getYouTubeID() + " "
                + ((YTPlayerStealSongEvent) this.events.get(4)).getRequester());
        assertEquals("a song", ((YTPlayerSongRequestEvent) this.events.get(5)).getSearch());
        assertEquals("list", ((YTPlayerLoadPlaylistEvent) this.events.get(6)).getPlaylist());
        assertEquals("sr1", ((YTPlayerDeleteSREvent) this.events.get(7)).getId());
        assertEquals("pl1", ((YTPlayerDeletePlaylistByIDEvent) this.events.get(8)).getYouTubeID());

        this.events.clear();
        Page other = this.page(true);
        this.frame(other, new JSONObject().put("command", "skipsong"));
        this.frame(other, new JSONObject().put("status", new JSONObject().put("volume", 5)));
        assertEquals(List.of(), this.events);
    }

    /**
     * The requests any page may send once the player is connected: lists, the allowed settings tables, the module switch and the pong
     */
    @Test
    void answersPageRequests() {
        this.connectPlayer();
        Page page = this.page(true);
        for (String query : List.of("songlist", "playlist", "currentsong", "other")) {
            this.frame(page, new JSONObject().put("query", query));
        }
        assertEquals(List.of(YTPlayerRequestSonglistEvent.class, YTPlayerRequestPlaylistEvent.class, YTPlayerRequestCurrentSongEvent.class),
                this.events.stream().map(Object::getClass).toList());

        when(this.database.keys("ytSettings", "")).thenReturn(new String[]{"volume", "playlist"});
        when(this.database.get("ytSettings", "", "volume")).thenReturn("50");
        when(this.database.get("ytSettings", "", "playlist")).thenReturn(null);
        this.frame(page, new JSONObject().put("dbquery", true).put("query_id", "q").put("table", "ytSettings"));
        assertEquals("{\"query_id\":\"q\",\"volume\":\"50\",\"playlist\":null}", page.sent.get(0));
        this.frame(page, new JSONObject().put("dbquery", true).put("query_id", "q2").put("table", "panelUser"));
        this.frame(page, new JSONObject().put("dbquery", true).put("query_id", "q3").put("table", "ytsettings"));
        assertEquals(1, page.sent.size());

        when(this.database.get("modules", null, "./systems/youtubePlayer.js")).thenReturn("true");
        this.frame(page, new JSONObject().put("is_module_enabled", true).put("query_id", "m"));
        assertEquals("{\"query_id\":\"m\",\"enabled\":\"true\"}", page.sent.get(1));

        Instant before = (Instant) page.attributes.get("lastPong");
        page.attributes.put("lastPong", Instant.EPOCH);
        this.frame(page, new JSONObject().put("pong", true));
        assertTrue(((Instant) page.attributes.get("lastPong")).compareTo(before) >= 0);
    }

    /**
     * The player saves its settings table, which reloads the player settings; other tables are not written
     */
    @Test
    void savesThePlayerSettings() {
        Page page = this.connectPlayer();
        this.frame(page, new JSONObject().put("dbupdate", true).put("query_id", "u")
                .put("update", new JSONObject().put("table", "ytSettings").put("key", "volume").put("value", "30")));
        verify(this.database).set("ytSettings", "volume", "30");
        assertEquals("{\"query_id\":\"u\"}", page.sent.get(page.sent.size() - 1));
        CommandEvent reload = (CommandEvent) this.events.get(0);
        assertEquals("itbot reloadyt ", reload.getSender() + " " + reload.getCommand() + " " + reload.getArguments());

        int sent = page.sent.size();
        this.frame(page, new JSONObject().put("dbupdate", true).put("query_id", "u2")
                .put("update", new JSONObject().put("table", "panelUser").put("key", "k").put("value", "v")));
        verify(this.database, never()).set(eq("panelUser"), anyString(), anyString());
        assertEquals(sent, page.sent.size());
    }

    /**
     * The frames sent to the player
     */
    @Test
    void sendsCommandsToThePlayer() {
        this.player.play("yt1", "A \"song\"", "3:00", "viewer", 2);
        this.player.pause();
        this.player.currentId();
        this.player.setVolume(101);
        this.player.setVolume(-1);
        this.player.setVolume(100);
        this.player.sendJSONToAll("raw");
        assertEquals(List.of("{\"command\":{\"play\":\"yt1\",\"duration\":\"3:00\",\"title\":\"A \\\"song\\\"\",\"requester\":\"viewer\",\"index\":2}}",
                "{\"command\":\"pause\"}", "{\"command\":\"querysong\"}", "{\"command\":{\"setvolume\":100}}", "raw"), this.broadcast);
        assertEquals(100, this.player.getVolume());
    }

    /**
     * The ping runs every 3 seconds from the first registration, pings each page, closes one that has not answered for 12 seconds and stops
     * when the bot stops
     */
    @Test
    void pingsThePages() {
        this.player.register();
        this.player.register();
        verify(this.scheduler).scheduleAtFixedRate(any(Runnable.class), any(Instant.class), any(Duration.class));
        ArgumentCaptor<Runnable> stop = ArgumentCaptor.forClass(Runnable.class);
        verify(this.stopCoordinator).register(eq(StopCoordinator.Step.YOUTUBE_PLAYER), stop.capture());
        Page fresh = this.page(true);
        fresh.attributes.put("lastPong", Instant.now());
        Page stale = this.page(true);
        stale.attributes.put("lastPong", Instant.now().minusSeconds(13));
        Page unknown = this.page(true);
        this.ping.get().run();
        assertEquals(List.of("{\"ping\":\"ping\"}"), fresh.sent);
        assertEquals(List.of(), stale.sent);
        assertEquals(WebSocketCloseStatus.POLICY_VIOLATION, stale.closed.get());
        assertEquals(List.of("{\"ping\":\"ping\"}"), unknown.sent);
        verify(this.future, never()).cancel(false);
        stop.getValue().run();
        verify(this.future).cancel(false);
    }
}
