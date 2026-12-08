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

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ScheduledFuture;

import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONStringer;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Component;

import io.netty.handler.codec.http.websocketx.WebSocketCloseStatus;
import reactor.core.publisher.Mono;
import tv.phantombot.app.StopCoordinator;
import tv.phantombot.config.CaselessProperties;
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
import tv.phantombot.twitch.BotIdentity;
import tv.phantombot.util.RandomStrings;
import tv.phantombot.web.data.DatabaseQueryService;
import tv.phantombot.web.panel.user.PanelUser;
import tv.phantombot.web.security.WsSharedRWTokenAuthenticationHandler;
import tv.phantombot.web.server.WsSession;
import tv.phantombot.web.server.WsSessionRegistry;

/**
 * The Song Requests player: which page on {@code /ws/ytplayer} is the player, its state and volume, the requests of the player pages and
 * the commands the scripts send to the player
 * <p>
 * The first page signed in with the read/write token, or as a config user, becomes the player if a YouTube key is set. Another
 * read/write page is told it is a second connection and closed, unless it sends the key the player was given, in which case it takes over
 *
 * @author mcawful
 */
@Component
public class YouTubePlayerService {

    private static final String PATH = "/ws/ytplayer";
    private static final String ATTR_IS_PLAYER = "isPlayer";
    private static final String ATTR_LAST_PONG = "lastPong";
    private static final String[] ALLOWED_DB_QUERY_TABLES = new String[]{"ytSettings", "yt_playlists_registry"};
    private static final String[] ALLOWED_DB_UPDATE_TABLES = new String[]{"ytSettings"};

    /**
     * What a frame's page is to the player
     */
    private enum Role {
        /**
         * A read/write page while another page is the player
         */
        OTHER_PAGE,
        /**
         * A read-only page while no page is the player
         */
        IGNORED,
        /**
         * The page that has just become the player
         */
        NEW_PLAYER,
        /**
         * A page that would have become the player, but no YouTube key is set
         */
        NO_KEY,
        /**
         * The player, or a read-only page while a page is the player
         */
        CONNECTED
    }

    private final WsSessionRegistry wsSessions;
    private final DatabaseQueryService database;
    private final CaselessProperties caselessProperties;
    private final EventBus eventBus;
    private final BotIdentity botIdentity;
    private final TaskScheduler taskScheduler;
    private final StopCoordinator stopCoordinator;
    /**
     * Guards the fields below it
     */
    private final Object lock = new Object();
    private int currentVolume;
    private int currentState = -10;
    private boolean clientConnected;
    private String k = null;
    private int bufferCounter;
    private ScheduledFuture<?> ping = null;

    /**
     * Constructor
     *
     * @param wsSessions the open WebSocket connections
     * @param database the database reads and writes of the player
     * @param caselessProperties the bot's settings, for the YouTube key
     * @param eventBus gets the player's events
     * @param botIdentity the bot's name, which reloads the player's settings
     * @param taskScheduler runs the ping
     * @param stopCoordinator stops the ping when the bot stops
     */
    public YouTubePlayerService(WsSessionRegistry wsSessions, DatabaseQueryService database, CaselessProperties caselessProperties, EventBus eventBus,
            BotIdentity botIdentity, TaskScheduler taskScheduler, StopCoordinator stopCoordinator) {
        this.wsSessions = wsSessions;
        this.database = database;
        this.caselessProperties = caselessProperties;
        this.eventBus = eventBus;
        this.botIdentity = botIdentity;
        this.taskScheduler = taskScheduler;
        this.stopCoordinator = stopCoordinator;
    }

    /**
     * Pings the player pages every 3 seconds, and closes a page that did not answer for 12 seconds. Only the first call starts it; the
     * ping stops when the bot stops
     */
    public void startPing() {
        synchronized (this.lock) {
            if (this.ping != null) {
                return;
            }

            ScheduledFuture<?> future = this.taskScheduler.scheduleAtFixedRate(this::ping, Instant.now().plusSeconds(3), Duration.ofSeconds(3));
            this.ping = future;
            this.stopCoordinator.register(StopCoordinator.Step.YOUTUBE_PLAYER, () -> future.cancel(false));
        }
    }

    private void ping() {
        List<WsSession> sessions = this.wsSessions.getSessions(PATH);
        Instant valid = Instant.now().minusSeconds(12);

        sessions.forEach((c) -> {
            Instant lastPong = c.getAttribute(ATTR_LAST_PONG);
            if (lastPong != null && lastPong.isBefore(valid)) {
                c.close(WebSocketCloseStatus.POLICY_VIOLATION);
            } else {
                JSONStringer jsonObject = new JSONStringer();

                jsonObject.object().key("ping").value("ping").endObject();
                c.send(jsonObject.toString());
            }
        });
    }

    /**
     * Marks the player as gone when its page closes
     *
     * @param session the page's connection
     */
    public void closed(WsSession session) {
        if (Boolean.TRUE.equals(session.getAttribute(ATTR_IS_PLAYER))) {
            synchronized (this.lock) {
                this.clientConnected = false;
            }
            this.eventBus.postAsync(new YTPlayerDisconnectEvent());
        }
    }

    /**
     * Handles a frame from a player page
     *
     * @param session the page's connection
     * @param text the frame
     */
    public void handleFrame(WsSession session, String text) {
        session.setAttributeIfAbsent(ATTR_IS_PLAYER, Boolean.FALSE);
        session.setAttributeIfAbsent(ATTR_LAST_PONG, Instant.now());

        if (text == null) {
            return;
        }

        PanelUser user = session.getAttribute(WsSharedRWTokenAuthenticationHandler.ATTR_AUTH_USER);
        boolean isPlayer = Boolean.TRUE.equals(session.getAttribute(ATTR_IS_PLAYER));
        Boolean readOnly = session.getAttribute(WsSharedRWTokenAuthenticationHandler.ATTR_IS_READ_ONLY);
        boolean hasYTKey = !this.caselessProperties.getProperty("youtubekey", "").isEmpty();
        Role role;
        String key;

        synchronized (this.lock) {
            if (this.clientConnected && !isPlayer && Boolean.FALSE.equals(readOnly)) {
                role = Role.OTHER_PAGE;
            } else if (!this.clientConnected && !Boolean.FALSE.equals(readOnly) && (user == null || !user.isConfigUser())) {
                role = Role.IGNORED;
            } else if (!this.clientConnected) {
                this.k = RandomStrings.generate(12, false);
                this.clientConnected = hasYTKey;
                role = hasYTKey ? Role.NEW_PLAYER : Role.NO_KEY;
            } else {
                role = Role.CONNECTED;
            }
            key = this.k;
        }

        switch (role) {
            case OTHER_PAGE -> {
                this.otherPage(session, new JSONObject(text), key);
                return;
            }
            case IGNORED -> {
                return;
            }
            case NEW_PLAYER, NO_KEY -> {
                JSONStringer jso = new JSONStringer();
                session.send(jso.object().key("ytkeycheck").value(hasYTKey).key("k").value(key).endObject().toString());

                if (role == Role.NO_KEY) {
                    tv.phantombot.console.err.println("A YouTube API key has not been configured. Please review the instructions in the guides at "
                            + "https://phantombot.dev/");
                    return;
                }

                session.setAttribute(ATTR_IS_PLAYER, Boolean.TRUE);
                isPlayer = true;
                this.eventBus.postAsync(new YTPlayerConnectEvent());
            }
            default -> {
            }
        }

        JSONObject jso;

        try {
            jso = new JSONObject(text);
        } catch (JSONException ex) {
            tv.phantombot.console.err.logStackTrace(ex);
            return;
        }

        if (isPlayer) {
            this.handleRestrictedCommands(session, jso);
        }

        this.handleUnrestrictedCommands(session, jso);
    }

    /**
     * Answers a read/write page while another page is the player: with the player's key it takes over, waiting a second for the old player
     * to close; without it, it is told it is a second connection and closed
     *
     * @param session the page's connection
     * @param jsoo the frame
     * @param key the key the player was given
     */
    private void otherPage(WsSession session, JSONObject jsoo, String key) {
        if (key != null && jsoo.has("authenticate") && jsoo.has("k") && !jsoo.isNull("k") && jsoo.getString("k").equals(key)) {
            this.wsSessions.getSessions(PATH).forEach((c) -> {
                if (Boolean.TRUE.equals(c.getAttribute(ATTR_IS_PLAYER))) {
                    c.close(WebSocketCloseStatus.POLICY_VIOLATION);
                }
            });
            Mono.delay(Duration.ofSeconds(1)).block();
            JSONStringer jsonObject = new JSONStringer();
            session.send(jsonObject.object().key("ping").value("ping").endObject().toString());
        } else {
            JSONStringer jso = new JSONStringer();
            session.send(jso.object().key("secondconnection").value(true).endObject().toString());
            session.close(WebSocketCloseStatus.NORMAL_CLOSURE);
        }
    }

    private void handleRestrictedCommands(WsSession session, JSONObject jso) {
        String dataString;

        if (jso.has("status")) {
            this.handleStatus(jso);
        } else if (jso.has("dbupdate")) {
            try {
                this.handleDBUpdate(session, jso.getString("query_id"), jso.getJSONObject("update").getString("table"),
                        jso.getJSONObject("update").getString("key"), jso.getJSONObject("update").getString("value"));
            } catch (JSONException ex) {
                tv.phantombot.console.err.logStackTrace(ex);
            }
        } else if (jso.has("deletesr")) {
            try {
                dataString = jso.getString("deletesr");
                this.eventBus.postAsync(new YTPlayerDeleteSREvent(dataString));
            } catch (JSONException ex) {
                tv.phantombot.console.err.logStackTrace(ex);
            }
        } else if (jso.has("deletepl")) {
            try {
                dataString = jso.getString("deletepl");
                this.eventBus.postAsync(new YTPlayerDeletePlaylistByIDEvent(dataString));
            } catch (JSONException ex) {
                tv.phantombot.console.err.logStackTrace(ex);
            }
        } else if (jso.has("command")) {
            this.handleCommand(jso);
        }
    }

    private void handleStatus(JSONObject jso) {
        JSONObject jsonStatus;
        int dataInt;

        try {
            jsonStatus = jso.getJSONObject("status");
            if (jsonStatus.has("state")) {
                dataInt = jsonStatus.getInt("state");
                boolean skip = false;
                boolean changed = false;
                synchronized (this.lock) {
                    /* If the current status is buffering and then we receive an unstarted event, then the player
                        * is stuck. This normally happens with videos that are not allowed to play in the region
                        * and are not returned as such by the API lookup. Skip the song.  But, only skip the song if
                        * we get back the buffering state a few times.
                     */
                    if (this.currentState == 3 && dataInt == -1) {
                        this.currentState = dataInt;

                        if (this.bufferCounter++ == 3) {
                            skip = true;
                            this.bufferCounter = 0;
                        }
                    } else {
                        this.bufferCounter = 0;
                        this.currentState = dataInt == 200 ? this.currentState : dataInt;
                        changed = true;
                    }
                }

                if (skip) {
                    this.eventBus.postAsync(new YTPlayerSkipSongEvent());
                } else if (changed) {
                    this.eventBus.postAsync(new YTPlayerStateEvent(YTPlayerState.getStateFromId(dataInt)));
                }
            } else if (jsonStatus.has("ready")) {
                this.setCurrentState(-2);
                this.eventBus.postAsync(new YTPlayerStateEvent(YTPlayerState.NEW));
            } else if (jsonStatus.has("readypause")) {
                this.setCurrentState(-3);
                this.eventBus.postAsync(new YTPlayerStateEvent(YTPlayerState.NEWPAUSE));
            } else if (jsonStatus.has("currentid")) {
                String dataString = jsonStatus.getString("currentid");
                this.eventBus.postAsync(new YTPlayerCurrentIdEvent(dataString));
            } else if (jsonStatus.has("volume")) {
                dataInt = jsonStatus.getInt("volume");
                this.setCurrentVolume(dataInt);
                this.eventBus.postAsync(new YTPlayerVolumeEvent(dataInt));
            } else if (jsonStatus.has("errorcode")) {
                dataInt = jsonStatus.getInt("errorcode");
                tv.phantombot.console.err.println("Skipping song, YouTube has thrown an error: " + dataInt);
                this.eventBus.postAsync(new YTPlayerSkipSongEvent());
            }
        } catch (JSONException ex) {
            tv.phantombot.console.err.logStackTrace(ex);
        }
    }

    private void handleCommand(JSONObject jso) {
        try {
            switch (jso.getString("command")) {
                case "togglerandom":
                    this.eventBus.postAsync(new YTPlayerRandomizeEvent());
                    break;
                case "skipsong":
                    this.eventBus.postAsync(new YTPlayerSkipSongEvent());
                    break;
                case "stealsong":
                    if (jso.has("youTubeID")) {
                        this.eventBus.postAsync(new YTPlayerStealSongEvent(jso.getString("youTubeID"), jso.getString("requester")));
                    } else {
                        this.eventBus.postAsync(new YTPlayerStealSongEvent());
                    }
                    break;
                case "songrequest":
                    if (jso.has("search")) {
                        String dataString = jso.getString("search");
                        this.eventBus.postAsync(new YTPlayerSongRequestEvent(dataString));
                    }
                    break;
                case "loadpl":
                    this.eventBus.postAsync(new YTPlayerLoadPlaylistEvent(jso.getString("playlist")));
                    break;
                case "deletecurrent":
                    this.eventBus.postAsync(new YTPlayerDeleteCurrentEvent());
                    break;
                default:
                    break;
            }
        } catch (JSONException ex) {
            tv.phantombot.console.err.logStackTrace(ex);
        }
    }

    private void handleUnrestrictedCommands(WsSession session, JSONObject jso) {
        if (jso.has("query")) {
            try {
                switch (jso.getString("query")) {
                    case "songlist":
                        this.eventBus.postAsync(new YTPlayerRequestSonglistEvent());
                        break;
                    case "playlist":
                        this.eventBus.postAsync(new YTPlayerRequestPlaylistEvent());
                        break;
                    case "currentsong":
                        this.eventBus.postAsync(new YTPlayerRequestCurrentSongEvent());
                        break;
                    default:
                        break;
                }
            } catch (JSONException ex) {
                tv.phantombot.console.err.logStackTrace(ex);
            }
        } else if (jso.has("dbquery")) {
            try {
                this.handleDBQuery(session, jso.getString("query_id"), jso.getString("table"));
            } catch (JSONException ex) {
                tv.phantombot.console.err.logStackTrace(ex);
            }
        } else if (jso.has("pong")) {
            session.setAttribute(ATTR_LAST_PONG, Instant.now());
        } else if (jso.has("is_module_enabled")) {
            try {
                this.handleIsModuleEnabled(session, jso.getString("query_id"));
            } catch (JSONException ex) {
                tv.phantombot.console.err.logStackTrace(ex);
            }
        }
    }

    /**
     * Sends every key and value of one of the player's settings tables
     *
     * @param session the page's connection
     * @param id the request's id
     * @param table the table; other tables are ignored
     */
    public void handleDBQuery(WsSession session, String id, String table) throws JSONException {
        if (!Arrays.stream(ALLOWED_DB_QUERY_TABLES).anyMatch(t -> t.equals(table))) {
            return;
        }

        JSONStringer jsonObject = new JSONStringer();

        jsonObject.object().key("query_id").value(id);

        String[] dbKeys = this.database.keys(table, "");
        for (String dbKey : dbKeys) {
            String value = this.database.get(table, "", dbKey);
            jsonObject.key(dbKey).value(value);
        }

        jsonObject.endObject();
        session.send(jsonObject.toString());
    }

    /**
     * Sends whether the Song Requests module is enabled
     *
     * @param session the page's connection
     * @param id the request's id
     */
    public void handleIsModuleEnabled(WsSession session, String id) throws JSONException {
        JSONStringer jsonObject = new JSONStringer();

        jsonObject.object().key("query_id").value(id);

        jsonObject.key("enabled").value(this.database.get("modules", null, "./systems/youtubePlayer.js"));
        jsonObject.endObject();

        session.send(jsonObject.toString());
    }

    /**
     * Saves one of the player's settings and has the script reload them
     *
     * @param session the player's connection
     * @param id the request's id
     * @param table the table; other tables are ignored
     * @param key the key
     * @param value the value
     */
    public void handleDBUpdate(WsSession session, String id, String table, String key, String value) throws JSONException {
        if (!Arrays.stream(ALLOWED_DB_UPDATE_TABLES).anyMatch(t -> t.equals(table))) {
            return;
        }

        JSONStringer jsonObject = new JSONStringer();
        this.database.set(table, key, value);

        this.eventBus.postAsync(new CommandEvent(this.botIdentity.getBotName(), "reloadyt", ""));
        jsonObject.object().key("query_id").value(id).endObject();
        session.send(jsonObject.toString());
    }

    private void setCurrentVolume(int currentVolume) {
        synchronized (this.lock) {
            this.currentVolume = currentVolume;
        }
    }

    private void setCurrentState(int currentState) {
        synchronized (this.lock) {
            this.currentState = currentState;
        }
    }

    /**
     * Tells the player to play a song
     *
     * @param youtubeID the video id
     * @param songTitle the title
     * @param duration the length
     * @param requester who asked for it
     * @param index its place in the list
     */
    public void play(String youtubeID, String songTitle, String duration, String requester, int index) throws JSONException {
        JSONStringer jso = new JSONStringer();

        jso.object();
        jso.key("command");
        jso.object();
        jso.key("play").value(youtubeID);
        jso.key("duration").value(duration);
        jso.key("title").value(songTitle);
        jso.key("requester").value(requester);
        jso.key("index").value(index);
        jso.endObject();
        jso.endObject();
        this.sendJSONToAll(jso.toString());
    }

    /**
     * Tells the player to pause or resume
     */
    public void pause() throws JSONException {
        JSONStringer jso = new JSONStringer();
        this.sendJSONToAll(jso.object().key("command").value("pause").endObject().toString());
    }

    /**
     * Asks the player for the id of the song it is playing
     */
    public void currentId() throws JSONException {
        JSONStringer jso = new JSONStringer();
        this.sendJSONToAll(jso.object().key("command").value("querysong").endObject().toString());
    }

    /**
     * Sets the player's volume
     *
     * @param volume the volume, from 0 to 100; other values are ignored
     */
    public void setVolume(int volume) throws JSONException {
        JSONStringer jso = new JSONStringer();
        if (!(volume > 100 || volume < 0)) {
            this.setCurrentVolume(volume);
            this.sendJSONToAll(jso.object().key("command").object().key("setvolume").value(volume).endObject().endObject().toString());
        }
    }

    /**
     * Returns the player's volume
     *
     * @return the volume
     */
    public int getVolume() {
        synchronized (this.lock) {
            return this.currentVolume;
        }
    }

    /**
     * Returns the player's state, as the ids of {@link YTPlayerState}
     *
     * @return the state
     */
    public int getPlayerState() {
        synchronized (this.lock) {
            return this.currentState;
        }
    }

    /**
     * Sends text to every player page
     *
     * @param jsonString the text
     */
    public void sendJSONToAll(String jsonString) {
        this.wsSessions.broadcast(PATH, jsonString, true);
    }
}
