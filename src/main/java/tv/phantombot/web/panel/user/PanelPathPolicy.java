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
package tv.phantombot.web.panel.user;

import io.netty.handler.codec.http.QueryStringDecoder;

/**
 * The paths a panel user may open: the setup and OAuth pages only for the logins from botlogin.txt that can manage
 * users, and the Song Requests player only with full access to the youtube player section
 *
 * @author Sartharon
 * @author mcawful
 */
public final class PanelPathPolicy {

    private PanelPathPolicy() {
    }

    /**
     * Checks if the {@link PanelUser panel user} is allowed to access a uri
     *
     * @param user       The user
     * @param requestUri The requested uri; {@code null} to skip the check
     * @return {@code true} if the user is allowed to access the uri
     */
    public static boolean isAllowed(PanelUser user, String requestUri) {
        if (requestUri != null) {
            String uri;
            String path;

            // The decoded path is checked as well, since that is the path the server serves
            try {
                path = new QueryStringDecoder(requestUri).path();
                uri = requestUri + "\n" + path;
            } catch (IllegalArgumentException ex) {
                return false;
            }

            if ((uri.contains("/setup/") || uri.contains("/oauth/"))
                    && (!user.isConfigUser() || !user.canManageUsers())) {
                return false;
            }
            if ((uri.contains("/ytplayer/") || path.equals("/ytplayer")) && !(user.getPermission().containsKey("youtube player")
                    && user.getPermission().get("youtube player").equals(PanelPermission.READ_WRITE))) {
                return false;
            }
        }

        return true;
    }
}
