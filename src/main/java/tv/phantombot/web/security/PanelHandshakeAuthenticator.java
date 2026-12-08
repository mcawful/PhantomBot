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

import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

import tv.phantombot.web.panel.user.PanelAuthenticationService;
import tv.phantombot.web.panel.user.PanelUser;
import tv.phantombot.web.passkeys.PanelSession;
import tv.phantombot.web.passkeys.PanelSessionStore;
import tv.phantombot.web.server.WsSession;

/**
 * Signs panel WebSocket connections in as panel users: with a passkey session started on the same origin, the {@code Authorization}
 * header or the {@code panellogin} cookie sent with the handshake, or a panel user's token sent in a frame
 * <p>
 * A connection signed in here is read-only, as one signed in with a panel user's token
 *
 * @author mcawful
 */
@Component
public final class PanelHandshakeAuthenticator implements WsHandshakeAuthenticator {

    private final PanelSessionStore sessionStore;
    private final CredentialsService credentials;
    private final PanelAuthenticationService authentication;

    /**
     * Constructor
     *
     * @param sessionStore the passkey sessions
     * @param credentials the logins and tokens
     * @param authentication checks panel logins and tokens
     */
    PanelHandshakeAuthenticator(PanelSessionStore sessionStore, CredentialsService credentials, PanelAuthenticationService authentication) {
        this.sessionStore = sessionStore;
        this.credentials = credentials;
        this.authentication = authentication;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean authenticate(WsSession session) {
        HttpHeaders headers = session.getHandshakeHeaders();
        PanelSession panelSession = this.sessionStore.find(headers);

        if (panelSession != null) {
            // A session only authenticates the page it was started from, and never falls back to the panellogin cookie
            PanelUser user = panelSession.getUser();
            if (user != null && panelSession.origin().equals(headers.getFirst(HttpHeaders.ORIGIN))) {
                session.setAttribute(WsAuthenticationHandler.ATTR_AUTHENTICATED, Boolean.TRUE);
                session.setAttribute(WsSharedRWTokenAuthenticationHandler.ATTR_IS_READ_ONLY, Boolean.TRUE);
                session.setAttribute(WsSharedRWTokenAuthenticationHandler.ATTR_AUTH_USER, user);
                session.setAttribute(WsSharedRWTokenAuthenticationHandler.ATTR_SESSION, panelSession);
                session.setAttribute(WsSharedRWTokenAuthenticationHandler.ATTR_HANDSHAKE_AUTH, Boolean.TRUE);
                return true;
            }

            return false;
        }

        if (this.credentials.current().panelLogin().isAuthorized(headers, null, session.getAttributes())) {
            PanelUser user = this.authentication.checkBase64(HttpBasicAuthenticationHandler.getAuthorizationString(headers), null);
            tv.phantombot.console.debug.println("user=" + (user == null ? "null" : user.getUsername() + (user.isConfigUser() ? " (config)" : "")));
            if (user != null) {
                session.setAttribute(WsAuthenticationHandler.ATTR_AUTHENTICATED, Boolean.TRUE);
                session.setAttribute(WsSharedRWTokenAuthenticationHandler.ATTR_IS_READ_ONLY, Boolean.TRUE);
                session.setAttribute(WsSharedRWTokenAuthenticationHandler.ATTR_AUTH_USER, user);
                session.setAttribute(WsSharedRWTokenAuthenticationHandler.ATTR_HANDSHAKE_AUTH, Boolean.TRUE);
                return true;
            }
        }

        return false;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public PanelUser findTokenUser(String token) {
        return this.authentication.checkToken(token);
    }
}
