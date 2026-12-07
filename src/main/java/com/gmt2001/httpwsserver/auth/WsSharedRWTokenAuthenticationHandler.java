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

import com.gmt2001.httpwsserver.WsSession;
import com.mcawful.PanelSessionManager;
import io.netty.handler.codec.http.websocketx.WebSocketCloseStatus;
import org.springframework.http.HttpHeaders;
import tv.phantombot.CaselessProperties;
import tv.phantombot.PhantomBotApplication;
import tv.phantombot.panel.PanelUser.PanelUser;
import tv.phantombot.panel.PanelUser.PanelUserHandler;

import java.util.Objects;
import java.util.function.Supplier;

import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONStringer;

/**
 * Provides a {@link WsAuthenticationHandler} that implements A Write/ReadOnly token-based authentication where all clients share the same tokens
 *
 * @author gmt2001
 */
public class WsSharedRWTokenAuthenticationHandler implements WsAuthenticationHandler {

    /**
     * Supplies the authorization token that grants read-only access
     */
    private final Supplier<String> readOnlyToken;
    /**
     * Supplies the authorization token that grants read-write access
     */
    private final Supplier<String> readWriteToken;
    /**
     * The maximum allowed auth failure responses before the connection is shut down
     */
    private final int maxAttempts;
    /**
     * An optional callback when a new connection authenticates successfully
     */
    private final Runnable authenticatedCallback;
    /**
     * Whether this instance is allow to authenticate headers against {@link PanelUser}
     */
    private final boolean allowPaneluser;
    /**
     * Represents the {@code ATTR_IS_READ_ONLY} attribute
     */
    public static final String ATTR_IS_READ_ONLY = "isReadOnly";
    /**
     * Represents the {@code ATTR_AUTH_ATTEMPTS} attribute
     */
    private static final String ATTR_AUTH_ATTEMPTS = "authAttempts";
    /**
     * Represents the {@code ATTR_AUTH_USER} attribute
     */
    public static final String ATTR_AUTH_USER = "authUser";
    /**
     * Represents the {@code ATTR_ORIGIN} attribute, the {@code Origin} header sent by the browser during the handshake
     */
    public static final String ATTR_ORIGIN = "origin";
    /**
     * Represents the {@code ATTR_SESSION} attribute, the passkey session that authenticated the connection, if any
     */
    public static final String ATTR_SESSION = "panelSession";
    /**
     * Represents the {@code ATTR_HANDSHAKE_AUTH} attribute, which is {@code true} if the connection was authenticated by the cookie or session
     * sent with its handshake, as opposed to a token sent in a frame
     */
    public static final String ATTR_HANDSHAKE_AUTH = "handshakeAuth";

    /**
     * Constructor
     *
     * @param readOnlyToken The authorization token that grants read-only access
     * @param readWriteToken The authorization token that grants read-write access
     * @param maxAttempts The maximum allowed auth failure responses before the connection is shut down
     */
    public WsSharedRWTokenAuthenticationHandler(String readOnlyToken, String readWriteToken, int maxAttempts) {
        this(readOnlyToken, readWriteToken, maxAttempts, null, false);
    }

    /**
     * Constructor
     *
     * @param readOnlyToken The authorization token that grants read-only access
     * @param readWriteToken The authorization token that grants read-write access
     * @param maxAttempts The maximum allowed auth failure responses before the connection is shut down
     * @param allowPaneluser Whether to allow authenticating via HTTP Headers to a {@link PanelUser}
     */
    public WsSharedRWTokenAuthenticationHandler(String readOnlyToken, String readWriteToken, int maxAttempts, boolean allowPaneluser) {
        this(readOnlyToken, readWriteToken, maxAttempts, null, allowPaneluser);
    }

    /**
     * Constructor
     *
     * @param readOnlyToken The authorization token that grants read-only access
     * @param readWriteToken The authorization token that grants read-write access
     * @param maxAttempts The maximum allowed auth failure responses before the connection is shut down
     * @param authenticatedCallback A callback to run when a connection authenticates successfully
     */
    public WsSharedRWTokenAuthenticationHandler(String readOnlyToken, String readWriteToken, int maxAttempts, Runnable authenticatedCallback) {
        this(readOnlyToken, readWriteToken, maxAttempts, authenticatedCallback, false);
    }

    /**
     * Constructor
     *
     * @param readOnlyToken The authorization token that grants read-only access
     * @param readWriteToken The authorization token that grants read-write access
     * @param maxAttempts The maximum allowed auth failure responses before the connection is shut down
     * @param authenticatedCallback A callback to run when a connection authenticates successfully
     * @param allowPaneluser Whether to allow authenticating via HTTP Headers to a {@link PanelUser}
     */
    public WsSharedRWTokenAuthenticationHandler(String readOnlyToken, String readWriteToken, int maxAttempts, Runnable authenticatedCallback, boolean allowPaneluser) {
        this(() -> readOnlyToken, () -> readWriteToken, maxAttempts, authenticatedCallback, allowPaneluser);
    }

    /**
     * Constructor
     * <p>
     * The tokens are read each time a connection tries to authenticate, so a changed token applies at once. Connections that are
     * already authenticated stay open
     *
     * @param readOnlyToken Supplies the authorization token that grants read-only access
     * @param readWriteToken Supplies the authorization token that grants read-write access
     * @param maxAttempts The maximum allowed auth failure responses before the connection is shut down
     * @param authenticatedCallback A callback to run when a connection authenticates successfully
     * @param allowPaneluser Whether to allow authenticating via HTTP Headers to a {@link PanelUser}
     */
    public WsSharedRWTokenAuthenticationHandler(Supplier<String> readOnlyToken, Supplier<String> readWriteToken, int maxAttempts, Runnable authenticatedCallback,
            boolean allowPaneluser) {
        this.readOnlyToken = readOnlyToken;
        this.readWriteToken = readWriteToken;
        this.maxAttempts = maxAttempts;
        this.authenticatedCallback = authenticatedCallback;
        this.allowPaneluser = allowPaneluser;
    }

    /**
     * Checks if the given frame has the correct token and closes the connection after {@link #maxAttempts} failed attempts
     *
     * Saves the authorization results in the session attributes and recalls them to keep the session authorized in subsequent frames
     *
     * If this is an authentication frame, or another frame when authentication already failed, sends a JSON-encoded frame defined as
     * {@code {"authresult": string:"true" or "false", "authtype": string:"none" or "read" or "read/write"}}
     *
     * @param session The {@link WsSession} of the connection
     * @param text The text of the frame to check; {@code null} for a binary frame
     * @return {@code true} if authorized; this method will also reply with the appropriate frames to continue the authentication sequence, or an
     * {@code Unauthorized} frame if authentication has been fully attempted and failed
     */
    @Override
    public boolean checkAuthorization(WsSession session, String text) {
        session.setAttributeIfAbsent(ATTR_AUTHENTICATED, Boolean.FALSE);
        session.setAttributeIfAbsent(ATTR_IS_READ_ONLY, Boolean.TRUE);
        session.setAttributeIfAbsent(ATTR_SENT_AUTH_REPLY, Boolean.FALSE);
        session.setAttributeIfAbsent(ATTR_AUTH_ATTEMPTS, 0);

        // A passkey session that has ended takes the authentication of the connection with it. This is checked
        // before anything else, because a connection that was authenticated by its handshake never has to send
        // an authenticate frame. The frame then gets the same reply as any other unauthenticated frame
        PanelSessionManager.Session panelSession = session.getAttribute(ATTR_SESSION);
        if (panelSession != null && !panelSession.isValid()) {
            this.invalidateAuthorization(session);
        }

        if (isTrue(session, ATTR_AUTHENTICATED) && isTrue(session, ATTR_SENT_AUTH_REPLY)) {
            PanelUser authUser = session.getAttribute(ATTR_AUTH_USER);
            if (authUser != null && !authUser.isEnabled()) {
                this.invalidateAuthorization(session);
                com.gmt2001.Console.debug.println("Invalidated");
                return false;
            }
            return true;
        }

        session.setAttribute(ATTR_AUTH_ATTEMPTS, (Integer) session.getAttribute(ATTR_AUTH_ATTEMPTS) + 1);

        String astr = "";
        String readOnly = this.readOnlyToken.get();
        String readWrite = this.readWriteToken.get();

        if (text != null) {
            try {
                JSONObject jso = new JSONObject(text);

                if (jso.has("authenticate") || jso.has("readauth")) {
                    com.gmt2001.Console.debug.println("TryAuth");
                    if (jso.has("authenticate")) {
                        astr = jso.getString("authenticate");
                    }

                    if (jso.has("readauth")) {
                        astr = jso.getString("readauth");
                    }

                    if (this.allowPaneluser && session.getAttribute(ATTR_AUTH_USER) != null) {
                        session.setAttribute(ATTR_AUTHENTICATED, Boolean.TRUE);
                        session.setAttribute(ATTR_SENT_AUTH_REPLY, Boolean.TRUE);
                        session.setAttribute(ATTR_IS_READ_ONLY, Boolean.TRUE);
                        com.gmt2001.Console.debug.println("HasUser");
                    } else if (astr.equals(readWrite)) {
                        session.setAttribute(ATTR_AUTHENTICATED, Boolean.TRUE);
                        session.setAttribute(ATTR_IS_READ_ONLY, Boolean.FALSE);
                        session.setAttribute(ATTR_SENT_AUTH_REPLY, Boolean.TRUE);
                        com.gmt2001.Console.debug.println("RWToken");
                    } else if (astr.equals(readOnly)) {
                        session.setAttribute(ATTR_AUTHENTICATED, Boolean.TRUE);
                        session.setAttribute(ATTR_IS_READ_ONLY, Boolean.TRUE);
                        session.setAttribute(ATTR_SENT_AUTH_REPLY, Boolean.TRUE);
                        com.gmt2001.Console.debug.println("ROToken");
                    }

                    if (this.allowPaneluser && session.getAttribute(ATTR_AUTH_USER) == null && !astr.equals(readOnly)) {
                        PanelUser user = PanelUserHandler.checkAuthTokenAndGetUser(astr);
                        com.gmt2001.Console.debug.println("user=" + (user == null ? "null" : user.getUsername() + (user.isConfigUser() ? " (config)" : "")));
                        // The player tokens are only for the player socket
                        if (user != null && !isPlayerUser(user)) {
                            session.setAttribute(ATTR_AUTHENTICATED, Boolean.TRUE);
                            session.setAttribute(ATTR_AUTH_USER, user);
                            session.setAttribute(ATTR_SENT_AUTH_REPLY, Boolean.TRUE);
                            session.setAttribute(ATTR_IS_READ_ONLY, Boolean.TRUE);
                        }
                    }
                }
            } catch (JSONException ex) {
                com.gmt2001.Console.debug.printStackTrace(ex);
            }
        }

        JSONStringer jsonObject = new JSONStringer();
        boolean authenticated = isTrue(session, ATTR_AUTHENTICATED);
        String hasAuth = authenticated ? "true" : "false";
        String authType = authenticated ? (isTrue(session, ATTR_IS_READ_ONLY) ? "read" : "read/write") : "none";
        jsonObject.object().key("authresult").value(hasAuth).key("authtype").value(authType).endObject();

        com.gmt2001.Console.debug.println("AuthResult [" + session.getRemoteAddress() + "] " + jsonObject.toString());
        session.send(jsonObject.toString());

        if (!authenticated) {
            com.gmt2001.Console.debug.println("wsauthfail");
            if ((Integer) session.getAttribute(ATTR_AUTH_ATTEMPTS) >= maxAttempts) {
                session.close(WebSocketCloseStatus.POLICY_VIOLATION);
            }
        } else if (this.authenticatedCallback != null) {
            this.authenticatedCallback.run();
        }

        return authenticated;
    }

    /**
     * Indicates if a {@link Boolean} attribute of the connection is {@code true}
     *
     * @param session The {@link WsSession} of the connection
     * @param name The name of the attribute
     * @return {@code true} if the attribute is set to {@code true}
     */
    private static boolean isTrue(WsSession session, String name) {
        return Boolean.TRUE.equals(session.getAttribute(name));
    }

    /**
     * Indicates if a panel user is one of the config users of the player socket
     *
     * @param user The panel user
     * @return {@code true} if the user is {@code <paneluser>_YT} or {@code <paneluser>_YT_RO} from botlogin.txt
     */
    private static boolean isPlayerUser(PanelUser user) {
        String panelUser = CaselessProperties.instance().getProperty("paneluser", "panel");
        return user.isConfigUser() && (user.getUsername().equals(panelUser + "_YT") || user.getUsername().equals(panelUser + "_YT_RO"));
    }

    /**
     * Removes the authentication of the connection. The connection stays open and can authenticate again with a token frame
     *
     * @param session The {@link WsSession} of the connection
     */
    @Override
    public void invalidateAuthorization(WsSession session) {
        session.setAttribute(ATTR_AUTHENTICATED, Boolean.FALSE);
        session.setAttribute(ATTR_IS_READ_ONLY, Boolean.TRUE);
        session.setAttribute(ATTR_AUTH_USER, null);
        session.setAttribute(ATTR_SESSION, null);
        session.setAttribute(ATTR_HANDSHAKE_AUTH, Boolean.FALSE);
    }

    /**
     * Checks if the handshake headers of the connection contain a valid login for a panel user, if enabled
     *
     * A connection authenticated here is read-only, as one authenticated by a panel user's token
     *
     * @param session The {@link WsSession} of the connection
     * @return {@code true} if authorized
     */
    @Override
    public boolean checkAuthorizationHeaders(WsSession session) {
        HttpHeaders headers = session.getHandshakeHeaders();
        String origin = headers.getFirst(HttpHeaders.ORIGIN);
        session.setAttribute(ATTR_ORIGIN, origin);

        PanelSessionManager.Session panelSession = this.allowPaneluser ? PanelSessionManager.getSession(headers) : null;

        if (panelSession != null) {
            // A session only authenticates the page it was started from, and never falls back to the panellogin cookie
            PanelUser user = panelSession.getUser();
            if (user != null && panelSession.origin().equals(origin)) {
                session.setAttribute(ATTR_AUTHENTICATED, Boolean.TRUE);
                session.setAttribute(ATTR_IS_READ_ONLY, Boolean.TRUE);
                session.setAttribute(ATTR_AUTH_USER, user);
                session.setAttribute(ATTR_SESSION, panelSession);
                session.setAttribute(ATTR_HANDSHAKE_AUTH, Boolean.TRUE);
                return true;
            }

            return false;
        }

        if (this.allowPaneluser && PhantomBotApplication.getBean(CredentialsService.class).current().panelLogin().isAuthorized(headers, null, session.getAttributes())) {
            PanelUser user = PanelUserHandler.checkLoginAndGetUserB64(HttpBasicAuthenticationHandler.getAuthorizationString(headers), null);
            com.gmt2001.Console.debug.println("user=" + (user == null ? "null" : user.getUsername() + (user.isConfigUser() ? " (config)" : "")));
            if (user != null) {
                session.setAttribute(ATTR_AUTHENTICATED, Boolean.TRUE);
                session.setAttribute(ATTR_IS_READ_ONLY, Boolean.TRUE);
                session.setAttribute(ATTR_AUTH_USER, user);
                session.setAttribute(ATTR_HANDSHAKE_AUTH, Boolean.TRUE);
                return true;
            }
        }

        return false;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public int hashCode() {
        return Objects.hash(readOnlyToken, readWriteToken, maxAttempts, authenticatedCallback, allowPaneluser);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean equals(Object obj) {
        if (this == obj)
            return true;
        if (obj == null)
            return false;
        if (getClass() != obj.getClass())
            return false;
        WsSharedRWTokenAuthenticationHandler other = (WsSharedRWTokenAuthenticationHandler) obj;
        return Objects.equals(readOnlyToken, other.readOnlyToken)
                && Objects.equals(readWriteToken, other.readWriteToken) && maxAttempts == other.maxAttempts
                && Objects.equals(authenticatedCallback, other.authenticatedCallback)
                && allowPaneluser == other.allowPaneluser;
    }
}
