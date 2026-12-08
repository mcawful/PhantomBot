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

import tv.phantombot.web.server.WsSession;

/**
 * Checks of the sign-in state of a WebSocket connection
 *
 * @author mcawful
 */
public final class WsSessions {

    /**
     * Static class
     */
    private WsSessions() {
    }

    /**
     * Indicates if a connection is read-only and has no panel user, such as one signed in with the read-only token. A connection whose
     * read-only state is not known yet counts as read-only
     *
     * @param session The connection
     * @return {@code true} if the connection is not known to be read/write and has no panel user
     */
    public static boolean isReadOnlyWithoutUser(WsSession session) {
        return !Boolean.FALSE.equals(session.getAttribute(WsSharedRWTokenAuthenticationHandler.ATTR_IS_READ_ONLY))
                && session.getAttribute(WsSharedRWTokenAuthenticationHandler.ATTR_AUTH_USER) == null;
    }
}
