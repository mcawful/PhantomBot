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
package tv.phantombot.web.security;

import tv.phantombot.web.panel.user.PanelUser;
import tv.phantombot.web.server.WsSession;

/**
 * Signs a WebSocket connection in as a panel user, with the login sent with its handshake or a token sent in a frame
 *
 * @author mcawful
 */
public interface WsHandshakeAuthenticator {

    /**
     * Signs a connection in with the login sent with its handshake. Sets the sign-in attributes of the connection when it succeeds, and
     * sends no frames
     *
     * @param session The connection; the headers are in {@link WsSession#getHandshakeHeaders()}
     * @return {@code true} if the connection signed in
     */
    boolean authenticate(WsSession session);

    /**
     * Finds the panel user of a token sent in an {@code authenticate} frame
     *
     * @param token The token
     * @return The enabled {@link PanelUser} with that token; {@code null} if none
     */
    PanelUser findTokenUser(String token);
}
