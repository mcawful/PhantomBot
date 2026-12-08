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

import tv.phantombot.scheduling.ExecutorService;
import tv.phantombot.util.RandomStrings;
import tv.phantombot.web.data.DatabaseQueryService;
import tv.phantombot.web.security.CredentialsService;
import tv.phantombot.web.security.WsAuthenticationHandler;
import tv.phantombot.web.security.WsSharedRWTokenAuthenticationHandler;
import tv.phantombot.web.server.WebHandlerRegistry;
import tv.phantombot.web.server.WsSessionRegistry;
import tv.phantombot.web.server.WsFrameHandler;
import tv.phantombot.web.server.WsSession;

import io.netty.handler.codec.http.websocketx.WebSocketCloseStatus;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONStringer;
import org.springframework.stereotype.Component;
import tv.phantombot.PhantomBot;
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
import tv.phantombot.web.panel.user.PanelUser;

/**
 *
 * @author gmt2001
 */
@Component
public class WsYTHandler implements WsFrameHandler {

    private static final String ATTR_IS_PLAYER = "isPlayer";
    private static final String ATTR_LAST_PONG = "lastPong";
    private static final String[] ALLOWED_DB_QUERY_TABLES = new String[]{"ytSettings", "yt_playlists_registry"};
    private static final String[] ALLOWED_DB_UPDATE_TABLES = new String[]{"ytSettings"};
    private final WsAuthenticationHandler authHandler;
    private int currentVolume;
    private int currentState = -10;
    private boolean clientConnected;
    private String k = null;
    private int bufferCounter;
    /**
     * The registered handlers
     */
    private final WebHandlerRegistry registry;
    /**
     * The open WebSocket connections
     */
    private final WsSessionRegistry wsSessions;
    /**
     * The database reads and writes of the player
     */
    private final DatabaseQueryService database;
    /**
     * Whether {@link #register()} has started the ping timer
     */
    private boolean pingStarted = false;

    /**
     * Constructor. The tokens are the ones written into the generated script files of the player pages, which are only written at startup
     *
     * @param credentials the logins and tokens
     * @param registry the registered handlers, which {@link #register()} adds this handler to
     * @param wsSessions the open WebSocket connections, which the frames are sent to
     * @param database the database reads and writes of the player
     */
    public WsYTHandler(CredentialsService credentials, WebHandlerRegistry registry, WsSessionRegistry wsSessions, DatabaseQueryService database) {
        this.authHandler = new WsSharedRWTokenAuthenticationHandler(() -> credentials.published().ytAuthRo(), () -> credentials.published().ytAuth(), 10,
                null, null);
        this.registry = registry;
        this.wsSessions = wsSessions;
        this.database = database;
    }

    /**
     * Registers this handler for its path, and starts pinging the player every 3 seconds the first time. Call it after
     * {@link CredentialsService#publish()}
     *
     * @return this handler
     */
    @Override
    public synchronized WsFrameHandler register() {
        this.registry.registerWsHandler("/ws/ytplayer", this);

        if (!this.pingStarted) {
            this.pingStarted = true;
            this.startPing();
        }

        return this;
    }

    /**
     * Pings the player every 3 seconds, and closes a connection that did not answer for 12 seconds
     */
    private void startPing() {
        ExecutorService.scheduleAtFixedRate(() -> {
            List<WsSession> sessions = this.wsSessions.getSessions("/ws/ytplayer");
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
        }, 3, 3, TimeUnit.SECONDS);
    }

    @Override
    public WsAuthenticationHandler getAuthHandler() {
        return authHandler;
    }

    /**
     * Marks the player as disconnected when its connection closes
     *
     * @param session The {@link WsSession} of the connection
     */
    @Override
    public void onClose(WsSession session) {
        if (Boolean.TRUE.equals(session.getAttribute(ATTR_IS_PLAYER))) {
            clientConnected = false;
            EventBus.instance().postAsync(new YTPlayerDisconnectEvent());
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void handleFrame(WsSession session, String text) {
        session.setAttributeIfAbsent(ATTR_IS_PLAYER, Boolean.FALSE);
        session.setAttributeIfAbsent(ATTR_LAST_PONG, Instant.now());

        if (text != null) {
            PanelUser user = session.getAttribute(WsSharedRWTokenAuthenticationHandler.ATTR_AUTH_USER);
            if (clientConnected && !Boolean.TRUE.equals(session.getAttribute(ATTR_IS_PLAYER)) && Boolean.FALSE.equals(session.getAttribute(WsSharedRWTokenAuthenticationHandler.ATTR_IS_READ_ONLY))) {
                JSONObject jsoo = new JSONObject(text);
                if (this.k != null && jsoo.has("authenticate") && jsoo.has("k") && !jsoo.isNull("k") && jsoo.getString("k").equals(this.k)) {
                    this.wsSessions.getSessions("/ws/ytplayer").forEach((c) -> {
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
                return;
            } else if (!clientConnected && !Boolean.FALSE.equals(session.getAttribute(WsSharedRWTokenAuthenticationHandler.ATTR_IS_READ_ONLY)) && (user == null || !user.isConfigUser())) {
                return;
            } else if (!clientConnected) {
                boolean hasYTKey = !PhantomBot.instance().isYouTubeKeyEmpty();
                this.k = RandomStrings.generate(12, false);
                JSONStringer jso = new JSONStringer();
                session.send(jso.object().key("ytkeycheck").value(hasYTKey).key("k").value(this.k).endObject().toString());

                if (!hasYTKey) {
                    tv.phantombot.console.err.println("A YouTube API key has not been configured. Please review the instructions in the guides at "
                            + "https://phantombot.dev/");
                    return;
                }

                clientConnected = true;
                session.setAttribute(ATTR_IS_PLAYER, Boolean.TRUE);
                EventBus.instance().postAsync(new YTPlayerConnectEvent());
            }

            JSONObject jso;

            try {
                jso = new JSONObject(text);
            } catch (JSONException ex) {
                tv.phantombot.console.err.logStackTrace(ex);
                return;
            }

            if (Boolean.TRUE.equals(session.getAttribute(ATTR_IS_PLAYER))) {
                handleRestrictedCommands(session, jso);
            }

            handleUnrestrictedCommands(session, jso);
        }
    }

    private void handleRestrictedCommands(WsSession session, JSONObject jso) {
        String dataString;

        if (jso.has("status")) {
            handleStatus(jso);
        } else if (jso.has("dbupdate")) {
            try {
                handleDBUpdate(session, jso.getString("query_id"), jso.getJSONObject("update").getString("table"),
                        jso.getJSONObject("update").getString("key"), jso.getJSONObject("update").getString("value"));
            } catch (JSONException ex) {
                tv.phantombot.console.err.logStackTrace(ex);
            }
        } else if (jso.has("deletesr")) {
            try {
                dataString = jso.getString("deletesr");
                EventBus.instance().postAsync(new YTPlayerDeleteSREvent(dataString));
            } catch (JSONException ex) {
                tv.phantombot.console.err.logStackTrace(ex);
            }
        } else if (jso.has("deletepl")) {
            try {
                dataString = jso.getString("deletepl");
                EventBus.instance().postAsync(new YTPlayerDeletePlaylistByIDEvent(dataString));
            } catch (JSONException ex) {
                tv.phantombot.console.err.logStackTrace(ex);
            }
        } else if (jso.has("command")) {
            handleCommand(jso);
        }
    }

    private void handleStatus(JSONObject jso) {
        JSONObject jsonStatus;
        int dataInt;

        try {
            jsonStatus = jso.getJSONObject("status");
            if (jsonStatus.has("state")) {
                dataInt = jsonStatus.getInt("state");
                /* If the current status is buffering and then we receive an unstarted event, then the player
                    * is stuck. This normally happens with videos that are not allowed to play in the region
                    * and are not returned as such by the API lookup. Skip the song.  But, only skip the song if
                    * we get back the buffering state a few times.
                 */
                if (getPlayerState() == 3 && dataInt == -1) {
                    setCurrentState(dataInt);

                    if (bufferCounter++ == 3) {
                        EventBus.instance().postAsync(new YTPlayerSkipSongEvent());
                        bufferCounter = 0;
                    }
                } else {
                    bufferCounter = 0;
                    int currentStateTmp = getPlayerState();
                    setCurrentState(dataInt == 200 ? currentStateTmp : dataInt);
                    YTPlayerState playerState = YTPlayerState.getStateFromId(dataInt);
                    EventBus.instance().postAsync(new YTPlayerStateEvent(playerState));
                }
            } else if (jsonStatus.has("ready")) {
                setCurrentState(-2);
                EventBus.instance().postAsync(new YTPlayerStateEvent(YTPlayerState.NEW));
            } else if (jsonStatus.has("readypause")) {
                setCurrentState(-3);
                EventBus.instance().postAsync(new YTPlayerStateEvent(YTPlayerState.NEWPAUSE));
            } else if (jsonStatus.has("currentid")) {
                String dataString = jsonStatus.getString("currentid");
                EventBus.instance().postAsync(new YTPlayerCurrentIdEvent(dataString));
            } else if (jsonStatus.has("volume")) {
                dataInt = jsonStatus.getInt("volume");
                setCurrentVolume(dataInt);
                EventBus.instance().postAsync(new YTPlayerVolumeEvent(dataInt));
            } else if (jsonStatus.has("errorcode")) {
                dataInt = jsonStatus.getInt("errorcode");
                tv.phantombot.console.err.println("Skipping song, YouTube has thrown an error: " + dataInt);
                EventBus.instance().postAsync(new YTPlayerSkipSongEvent());
            }
        } catch (JSONException ex) {
            tv.phantombot.console.err.logStackTrace(ex);
        }
    }

    private void handleCommand(JSONObject jso) {
        try {
            switch (jso.getString("command")) {
                case "togglerandom":
                    EventBus.instance().postAsync(new YTPlayerRandomizeEvent());
                    break;
                case "skipsong":
                    EventBus.instance().postAsync(new YTPlayerSkipSongEvent());
                    break;
                case "stealsong":
                    if (jso.has("youTubeID")) {
                        EventBus.instance().postAsync(new YTPlayerStealSongEvent(jso.getString("youTubeID"), jso.getString("requester")));
                    } else {
                        EventBus.instance().postAsync(new YTPlayerStealSongEvent());
                    }
                    break;
                case "songrequest":
                    if (jso.has("search")) {
                        String dataString = jso.getString("search");
                        EventBus.instance().postAsync(new YTPlayerSongRequestEvent(dataString));
                    }
                    break;
                case "loadpl":
                    EventBus.instance().postAsync(new YTPlayerLoadPlaylistEvent(jso.getString("playlist")));
                    break;
                case "deletecurrent":
                    EventBus.instance().postAsync(new YTPlayerDeleteCurrentEvent());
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
                        EventBus.instance().postAsync(new YTPlayerRequestSonglistEvent());
                        break;
                    case "playlist":
                        EventBus.instance().postAsync(new YTPlayerRequestPlaylistEvent());
                        break;
                    case "currentsong":
                        EventBus.instance().postAsync(new YTPlayerRequestCurrentSongEvent());
                        break;
                    default:
                        break;
                }
            } catch (JSONException ex) {
                tv.phantombot.console.err.logStackTrace(ex);
            }
        } else if (jso.has("dbquery")) {
            try {
                handleDBQuery(session, jso.getString("query_id"), jso.getString("table"));
            } catch (JSONException ex) {
                tv.phantombot.console.err.logStackTrace(ex);
            }
        } else if (jso.has("pong")) {
            session.setAttribute(ATTR_LAST_PONG, Instant.now());
        } else if (jso.has("is_module_enabled")) {
            try {
                handleIsModuleEnabled(session, jso.getString("query_id"));
            } catch (JSONException ex) {
                tv.phantombot.console.err.logStackTrace(ex);
            }
        }
    }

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

    public void handleIsModuleEnabled(WsSession session, String id) throws JSONException {
        JSONStringer jsonObject = new JSONStringer();

        jsonObject.object().key("query_id").value(id);

        jsonObject.key("enabled").value(PhantomBot.instance().getDataStore().get("modules", "./systems/youtubePlayer.js"));
        jsonObject.endObject();

        session.send(jsonObject.toString());
    }

    public void handleDBUpdate(WsSession session, String id, String table, String key, String value) throws JSONException {
        if (!Arrays.stream(ALLOWED_DB_UPDATE_TABLES).anyMatch(t -> t.equals(table))) {
            return;
        }

        JSONStringer jsonObject = new JSONStringer();
        this.database.set(table, key, value);

        EventBus.instance().postAsync(new CommandEvent(PhantomBot.instance().getBotName(), "reloadyt", ""));
        jsonObject.object().key("query_id").value(id).endObject();
        session.send(jsonObject.toString());
    }

    private synchronized void setCurrentVolume(int currentVolume) {
        this.currentVolume = currentVolume;
    }

    private synchronized void setCurrentState(int currentState) {
        this.currentState = currentState;
    }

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
        sendJSONToAll(jso.toString());
    }

    public void pause() throws JSONException {
        JSONStringer jso = new JSONStringer();
        sendJSONToAll(jso.object().key("command").value("pause").endObject().toString());
    }

    public void currentId() throws JSONException {
        JSONStringer jso = new JSONStringer();
        sendJSONToAll(jso.object().key("command").value("querysong").endObject().toString());
    }

    public void setVolume(int volume) throws JSONException {
        JSONStringer jso = new JSONStringer();
        if (!(volume > 100 || volume < 0)) {
            setCurrentVolume(volume);
            sendJSONToAll(jso.object().key("command").object().key("setvolume").value(volume).endObject().endObject().toString());
        }
    }

    public synchronized int getVolume() {
        return currentVolume;
    }

    public synchronized int getPlayerState() {
        return currentState;
    }

    public void sendJSONToAll(String jsonString) {
        this.wsSessions.broadcast("/ws/ytplayer", jsonString, true);
    }

    @Override
    public int hashCode() {
        return Objects.hash(authHandler, currentState, clientConnected, bufferCounter);
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj)
            return true;
        if (obj == null)
            return false;
        if (getClass() != obj.getClass())
            return false;
        WsYTHandler other = (WsYTHandler) obj;
        return Objects.equals(authHandler, other.authHandler) && currentState == other.currentState
                && clientConnected == other.clientConnected && bufferCounter == other.bufferCounter;
    }
}
