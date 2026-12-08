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
package tv.phantombot.web.panel;

import org.springframework.stereotype.Component;

import tv.phantombot.web.panel.user.PanelPermissionService;
import tv.phantombot.web.panel.user.PanelUser;
import tv.phantombot.web.security.WsSessions;
import tv.phantombot.web.security.WsSharedRWTokenAuthenticationHandler;
import tv.phantombot.web.server.WsSession;

/**
 * The permission checks of the panel socket's requests. A connection signed in with the read/write token has no panel user and may do
 * everything, so every check passes when there is no user
 *
 * @author mcawful
 */
@Component
public class PanelAccess {

    /**
     * The panel users' permissions
     */
    private final PanelPermissionService permissions;

    /**
     * Constructor
     *
     * @param permissions the panel users' permissions
     */
    public PanelAccess(PanelPermissionService permissions) {
        this.permissions = permissions;
    }

    /**
     * Returns the panel user a connection is signed in as
     *
     * @param session the connection
     * @return the user, or {@code null} for a connection signed in with a token
     */
    public PanelUser user(WsSession session) {
        return session.getAttribute(WsSharedRWTokenAuthenticationHandler.ATTR_AUTH_USER);
    }

    /**
     * Indicates if a user may read or write a panel section
     *
     * @param user the user, or {@code null}
     * @param name the section
     * @param write {@code true} for a write
     * @return {@code true} if allowed
     */
    public boolean section(PanelUser user, String name, boolean write) {
        return user == null || this.permissions.checkSectionAccess(user, name, write);
    }

    /**
     * Indicates if a user may read or write a database table, by the section the table belongs to
     *
     * @param user the user, or {@code null}
     * @param name the table
     * @param write {@code true} for a write
     * @return {@code true} if allowed
     */
    public boolean table(PanelUser user, String name, boolean write) {
        return user == null || this.permissions.checkDatabaseAccess(user, name, "", write);
    }

    /**
     * Indicates if a user may send an event to a script
     *
     * @param user the user, or {@code null}
     * @param script the script
     * @param args the event's arguments
     * @param browserSection the section the panel page sent
     * @return {@code true} if allowed
     */
    public boolean script(PanelUser user, String script, String[] args, String browserSection) {
        return user == null || this.permissions.checkScriptAccess(user, script, args, browserSection);
    }

    /**
     * Indicates if a user may run a command
     *
     * @param user the user, or {@code null}
     * @param command the command, without {@code !}
     * @param browserSection the section the panel page sent
     * @return {@code true} if allowed
     */
    public boolean command(PanelUser user, String command, String browserSection) {
        return user == null || this.permissions.checkCommandAccess(user, command, browserSection);
    }

    /**
     * Indicates if a user may manage the panel users
     *
     * @param user the user, or {@code null}
     * @return {@code true} if allowed
     */
    public boolean canManageUsers(PanelUser user) {
        return user == null || user.canManageUsers();
    }

    /**
     * Indicates if a connection is signed in with the read-only token, without a panel user
     *
     * @param session the connection
     * @return {@code true} for the read-only token
     */
    public boolean isReadOnlyToken(WsSession session) {
        return WsSessions.isReadOnlyWithoutUser(session);
    }

    /**
     * Indicates if a connection may send the requests that change something or reach outside the database: a connection with a
     * panel user, or one signed in with the read/write token
     *
     * @param session the connection
     * @return {@code true} if allowed
     */
    public boolean canUseRestricted(WsSession session) {
        return !this.isReadOnlyToken(session);
    }
}
