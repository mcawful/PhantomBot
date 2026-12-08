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

import java.util.Locale;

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

            String first = firstFolder(path);

            if ((uri.contains("/setup/") || uri.contains("/oauth/") || first.equals("setup") || first.equals("oauth"))
                    && (!user.isConfigUser() || !user.canManageUsers())) {
                return false;
            }
            if ((uri.contains("/ytplayer/") || first.equals("ytplayer")) && !(user.getPermission().containsKey("youtube player")
                    && user.getPermission().get("youtube player").equals(PanelPermission.READ_WRITE))) {
                return false;
            }
        }

        return true;
    }

    /**
     * Returns the first name of a path as the server's file system would read it: in lower case, and without the dots and
     * spaces at its end, which Windows drops when it opens a file
     *
     * @param path The decoded path
     * @return The first name; empty if there is none
     */
    private static String firstFolder(String path) {
        String name = path.startsWith("/") ? path.substring(1) : path;
        int slash = name.indexOf('/');

        if (slash >= 0) {
            name = name.substring(0, slash);
        }

        return name.replaceAll("[. ]+$", "").toLowerCase(Locale.ROOT);
    }
}
