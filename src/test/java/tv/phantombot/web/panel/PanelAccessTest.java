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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

import tv.phantombot.web.panel.user.PanelPermissionService;
import tv.phantombot.web.panel.user.PanelUser;
import tv.phantombot.web.security.WsSharedRWTokenAuthenticationHandler;
import tv.phantombot.web.server.WsSession;

/**
 * Checks {@link PanelAccess}: each check asks the panel users' permissions for a user, and passes without asking for a connection
 * signed in with a token
 *
 * @author mcawful
 */
class PanelAccessTest {

    private final PanelPermissionService permissions = mock(PanelPermissionService.class);
    private final PanelAccess access = new PanelAccess(this.permissions);
    private final PanelUser user = mock(PanelUser.class);

    private static WsSession session(Boolean readOnly, PanelUser user) {
        WsSession session = mock(WsSession.class);
        when(session.getAttribute(WsSharedRWTokenAuthenticationHandler.ATTR_IS_READ_ONLY)).thenReturn(readOnly);
        when(session.getAttribute(WsSharedRWTokenAuthenticationHandler.ATTR_AUTH_USER)).thenReturn(user);
        return session;
    }

    @Test
    void returnsTheSessionUser() {
        assertSame(this.user, this.access.user(session(Boolean.FALSE, this.user)));
        assertNull(this.access.user(session(Boolean.FALSE, null)));
    }

    @Test
    void checksSections() {
        when(this.permissions.checkSectionAccess(this.user, "audio", true)).thenReturn(true);
        assertTrue(this.access.section(this.user, "audio", true));
        assertFalse(this.access.section(this.user, "audio", false));
        assertTrue(this.access.section(null, "audio", true));
    }

    @Test
    void checksTablesBySection() {
        when(this.permissions.checkDatabaseAccess(this.user, "pricecom", "", false)).thenReturn(true);
        assertTrue(this.access.table(this.user, "pricecom", false));
        assertFalse(this.access.table(this.user, "pricecom", true));
        assertTrue(this.access.table(null, "pricecom", true));
    }

    @Test
    void checksScripts() {
        String[] args = {"a"};
        when(this.permissions.checkScriptAccess(this.user, "./x.js", args, "commands")).thenReturn(true);
        assertTrue(this.access.script(this.user, "./x.js", args, "commands"));
        assertFalse(this.access.script(this.user, "./x.js", args, "audio"));
        assertTrue(this.access.script(null, "./x.js", args, "audio"));
    }

    @Test
    void checksCommands() {
        when(this.permissions.checkCommandAccess(this.user, "addcom x", "commands")).thenReturn(true);
        assertTrue(this.access.command(this.user, "addcom x", "commands"));
        assertFalse(this.access.command(this.user, "addcom x", ""));
        assertTrue(this.access.command(null, "addcom x", ""));
    }

    @Test
    void checksUserManagement() {
        assertFalse(this.access.canManageUsers(this.user));
        when(this.user.canManageUsers()).thenReturn(true);
        assertTrue(this.access.canManageUsers(this.user));
        assertTrue(this.access.canManageUsers(null));
    }

    @Test
    void passesWithoutAUserWithoutAsking() {
        PanelPermissionService unused = mock(PanelPermissionService.class);
        PanelAccess token = new PanelAccess(unused);
        assertTrue(token.section(null, "x", true));
        assertTrue(token.table(null, "x", true));
        assertTrue(token.script(null, "x", new String[0], "x"));
        assertTrue(token.command(null, "x", "x"));
        assertTrue(token.canManageUsers(null));
        verifyNoInteractions(unused);
    }

    @Test
    void tellsTheReadOnlyToken() {
        assertTrue(this.access.isReadOnlyToken(session(Boolean.TRUE, null)));
        assertTrue(this.access.isReadOnlyToken(session(null, null)));
        assertFalse(this.access.isReadOnlyToken(session(Boolean.TRUE, this.user)));
        assertFalse(this.access.isReadOnlyToken(session(Boolean.FALSE, null)));
    }

    @Test
    void allowsRestrictedRequestsToUsersAndTheReadWriteToken() {
        assertTrue(this.access.canUseRestricted(session(Boolean.FALSE, null)));
        assertTrue(this.access.canUseRestricted(session(Boolean.TRUE, this.user)));
        assertTrue(this.access.canUseRestricted(session(Boolean.FALSE, this.user)));
        assertFalse(this.access.canUseRestricted(session(Boolean.TRUE, null)));
        assertFalse(this.access.canUseRestricted(session(null, null)));
    }
}
