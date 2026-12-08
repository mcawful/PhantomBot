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

import java.util.Objects;

import org.json.JSONException;
import org.springframework.stereotype.Component;

import tv.phantombot.web.security.CredentialsService;
import tv.phantombot.web.security.WsAuthenticationHandler;
import tv.phantombot.web.security.WsSharedRWTokenAuthenticationHandler;
import tv.phantombot.web.server.WebHandlerRegistry;
import tv.phantombot.web.server.WsFrameHandler;
import tv.phantombot.web.server.WsSession;

/**
 * The Song Requests player socket, {@code /ws/ytplayer}, and the object scripts reach as {@code $.ytplayer}. The player itself is
 * {@link YouTubePlayerService}
 *
 * @author gmt2001
 */
@Component
public class WsYTHandler implements WsFrameHandler {

    private final WsAuthenticationHandler authHandler;
    /**
     * The registered handlers
     */
    private final WebHandlerRegistry registry;
    /**
     * The player
     */
    private final YouTubePlayerService player;

    /**
     * Constructor. The tokens are the ones written into the generated script files of the player pages, which are only written at startup
     *
     * @param credentials the logins and tokens
     * @param registry the registered handlers, which {@link #register()} adds this handler to
     * @param player the player
     */
    public WsYTHandler(CredentialsService credentials, WebHandlerRegistry registry, YouTubePlayerService player) {
        this.authHandler = new WsSharedRWTokenAuthenticationHandler(() -> credentials.published().ytAuthRo(), () -> credentials.published().ytAuth(), 10,
                null, null);
        this.registry = registry;
        this.player = player;
    }

    /**
     * Registers this handler for its path, and starts pinging the player pages. Call it after {@link CredentialsService#publish()}
     *
     * @return this handler
     */
    @Override
    public WsFrameHandler register() {
        this.registry.registerWsHandler("/ws/ytplayer", this);
        this.player.startPing();
        return this;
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
        this.player.closed(session);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void handleFrame(WsSession session, String text) {
        this.player.handleFrame(session, text);
    }

    /**
     * @see YouTubePlayerService#handleDBQuery(WsSession, String, String)
     */
    public void handleDBQuery(WsSession session, String id, String table) throws JSONException {
        this.player.handleDBQuery(session, id, table);
    }

    /**
     * @see YouTubePlayerService#handleIsModuleEnabled(WsSession, String)
     */
    public void handleIsModuleEnabled(WsSession session, String id) throws JSONException {
        this.player.handleIsModuleEnabled(session, id);
    }

    /**
     * @see YouTubePlayerService#handleDBUpdate(WsSession, String, String, String, String)
     */
    public void handleDBUpdate(WsSession session, String id, String table, String key, String value) throws JSONException {
        this.player.handleDBUpdate(session, id, table, key, value);
    }

    /**
     * @see YouTubePlayerService#play(String, String, String, String, int)
     */
    public void play(String youtubeID, String songTitle, String duration, String requester, int index) throws JSONException {
        this.player.play(youtubeID, songTitle, duration, requester, index);
    }

    /**
     * @see YouTubePlayerService#pause()
     */
    public void pause() throws JSONException {
        this.player.pause();
    }

    /**
     * @see YouTubePlayerService#currentId()
     */
    public void currentId() throws JSONException {
        this.player.currentId();
    }

    /**
     * @see YouTubePlayerService#setVolume(int)
     */
    public void setVolume(int volume) throws JSONException {
        this.player.setVolume(volume);
    }

    /**
     * @see YouTubePlayerService#getVolume()
     */
    public int getVolume() {
        return this.player.getVolume();
    }

    /**
     * @see YouTubePlayerService#getPlayerState()
     */
    public int getPlayerState() {
        return this.player.getPlayerState();
    }

    /**
     * @see YouTubePlayerService#sendJSONToAll(String)
     */
    public void sendJSONToAll(String jsonString) {
        this.player.sendJSONToAll(jsonString);
    }

    @Override
    public int hashCode() {
        return Objects.hash(authHandler);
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
        return Objects.equals(authHandler, other.authHandler);
    }
}
