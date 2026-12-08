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
package tv.phantombot.web.server;

import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

import org.springframework.stereotype.Component;

import io.netty.handler.codec.http.websocketx.WebSocketCloseStatus;
import tv.phantombot.web.security.WsAuthenticationHandler;
import tv.phantombot.web.security.WsSharedRWTokenAuthenticationHandler;

/**
 * Keeps the open WebSocket connections that have passed the handshake, and sends frames to them
 *
 * @author mcawful
 */
@Component
public final class WsSessionRegistry {

    /**
     * The open connections
     */
    private final Queue<WsSession> sessions = new ConcurrentLinkedQueue<>();

    /**
     * Adds a connection that has passed the handshake
     *
     * @param ws The connection
     */
    void add(WsSession ws) {
        this.sessions.add(ws);
    }

    /**
     * Removes a closed connection
     *
     * @param ws The connection
     */
    void remove(WsSession ws) {
        this.sessions.remove(ws);
    }

    /**
     * Transmits a text frame to all authenticated clients that are connected to a specific URI and are not read-only
     *
     * @param uri The URI to filter clients by for the broadcast
     * @param text The text to transmit
     */
    public void broadcast(String uri, String text) {
        this.broadcast(uri, text, false);
    }

    /**
     * Transmits a text frame to all authenticated clients that are connected to a specific URI
     * <p>
     * Unless {@code includeReadOnly} is {@code true}, read-only clients without a panel user are skipped. A client whose read-only state is not
     * known yet counts as read-only
     *
     * @param uri The URI to filter clients by for the broadcast
     * @param text The text to transmit
     * @param includeReadOnly Whether to include read-only clients
     */
    public void broadcast(String uri, String text, boolean includeReadOnly) {
        tv.phantombot.console.debug.println("Broadcasting frame to Uri [" + uri + "]");
        this.sessions.forEach((ws) -> {
            boolean authenticated = Boolean.TRUE.equals(ws.getAttribute(WsAuthenticationHandler.ATTR_AUTHENTICATED));
            boolean uriMatch = uri.equals(ws.getUri());
            if (authenticated && uriMatch) {
                if (!includeReadOnly && !Boolean.FALSE.equals(ws.getAttribute(WsSharedRWTokenAuthenticationHandler.ATTR_IS_READ_ONLY))
                        && ws.getAttribute(WsSharedRWTokenAuthenticationHandler.ATTR_AUTH_USER) == null) {
                    tv.phantombot.console.debug.println("Did not broadcast to client [" + ws.getRemoteAddress() + "] Authenticated: t   Uri: " + ws.getUri()
                            + "   Uri match: t   Read-only: t");
                    return;
                }
                tv.phantombot.console.debug.println("Broadcast to client [" + ws.getRemoteAddress() + "]");
                ws.send(text);
            } else {
                tv.phantombot.console.debug.println("Did not broadcast to client [" + ws.getRemoteAddress() + "] Authenticated: " + (authenticated ? "t" : "f")
                        + "   Uri: " + ws.getUri() + "   Uri match: " + (uriMatch ? "t" : "f"));
            }
        });
    }

    /**
     * Gets the authenticated connections to a specific URI
     *
     * @param uri The URI to filter clients by
     * @return A copy of the list of connections
     */
    public List<WsSession> getSessions(String uri) {
        List<WsSession> list = new ArrayList<>();

        this.sessions.forEach((ws) -> {
            if (Boolean.TRUE.equals(ws.getAttribute(WsAuthenticationHandler.ATTR_AUTHENTICATED)) && uri.equals(ws.getUri())) {
                list.add(ws);
            }
        });

        return list;
    }

    /**
     * Sends a close frame with {@code 1001 Endpoint unavailable} to all connections and closes them
     */
    public void closeAll() {
        this.sessions.forEach((ws) -> ws.close(WebSocketCloseStatus.ENDPOINT_UNAVAILABLE));
    }
}
