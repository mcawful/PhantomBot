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
package com.gmt2001.httpwsserver.auth;

import com.gmt2001.httpwsserver.WsFrameHandler;
import com.gmt2001.httpwsserver.WsSession;

/**
 * Represents an Authentication Handler for a {@link WsFrameHandler}
 *
 * @author gmt2001
 */
public interface WsAuthenticationHandler {

    /**
     * Represents the {@code ATTR_AUTHENTICATED} attribute
     */
    String ATTR_AUTHENTICATED = "authenticated";

    /**
     * Represents the {@code attrSentAuthReply} attribute
     */
    public static final String ATTR_SENT_AUTH_REPLY = "sentAuthReply";

    /**
     * Checks if the given frame is a valid authentication frame, or if the connection has already been authenticated
     *
     * When returning {@code false}, this method MUST also send an {@code Authentication Required} frame back to the client
     *
     * @param session The {@link WsSession} of the connection
     * @param text The text of the frame to check; {@code null} for a binary frame
     * @return {@code true} if authorized
     */
    boolean checkAuthorization(WsSession session, String text);

    /**
     * Checks if the handshake headers of the connection contain a valid authorization, or if the connection has already been authenticated
     *
     * When returning {@code false}, this method MUST NOT send any frames back to the client
     *
     * @param session The {@link WsSession} of the connection; the headers are in {@link WsSession#getHandshakeHeaders()}
     * @return {@code true} if authorized
     */
    boolean checkAuthorizationHeaders(WsSession session);

    /**
     * Invalidates the authentication of the specified connection, if supported by the authentication handler
     *
     * @param session The {@link WsSession} of the connection
     * @throws UnsupportedOperationException Thrown if the selected authentication handler does not support this operation
     */
    void invalidateAuthorization(WsSession session);
}
