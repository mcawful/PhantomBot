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

import java.util.Base64;
import java.util.Map;
import java.util.Objects;

import org.springframework.http.HttpHeaders;

import tv.phantombot.util.crypto.Digest;
import tv.phantombot.web.passkeys.PanelSession;
import tv.phantombot.web.passkeys.PanelSessionManager;
import tv.phantombot.web.server.HttpServerPageHandler;

import tv.phantombot.web.panel.user.PanelUser;
import tv.phantombot.web.panel.user.PanelUserHandler;

/**
 * Checks HTTP Basic credentials, which can also be given in the {@code panellogin} cookie
 * <p>
 * This class only checks credentials. {@link WebSecurityConfiguration} sends the response when a request is refused
 *
 * @author gmt2001
 */
public class HttpBasicAuthenticationHandler {

    /**
     * The realm to present to the user
     */
    private final String realm;
    /**
     * The username required for valid authentication
     */
    private final String user;
    /**
     * The password required for valid authentication
     */
    private final String pass;
    /**
     * Whether this instance is allow to authenticate headers against {@link PanelUser}
     */
    private final boolean allowPaneluser;

    /**
     * Failed authentication redirects to this URI with 303 See Other
     */
    private final String loginUri;

    /**
     * Constructor
     *
     * @param realm The realm to present to the user
     * @param user The username required for valid authentication
     * @param pass The password required for valid authentication
     * @param loginUri The login page URI
     * @throws IllegalArgumentException If {@code realm} contains any double quotes or {@code user} contains any colons
     */
    public HttpBasicAuthenticationHandler(String realm, String user, String pass, String loginUri) {
        this(realm, user, pass, loginUri, false);
    }

    /**
     * Constructor
     *
     * @param realm The realm to present to the user
     * @param user The username required for valid authentication
     * @param pass The password required for valid authentication
     * @param loginUri The login page URI
     * @param allowPaneluser Whether this instance is allow to authenticate headers against {@link PanelUser}
     * @throws IllegalArgumentException If {@code realm} contains any double quotes or {@code user} contains any colons
     */
    public HttpBasicAuthenticationHandler(String realm, String user, String pass, String loginUri, boolean allowPaneluser) {
        if (realm.contains("\"") || user.contains(":")) {
            throw new IllegalArgumentException("Illegal realm or username. Realm must not contain double quotes, user must not contain colon");
        }

        this.realm = realm;
        this.user = user;
        this.pass = Digest.sha256(pass);
        this.loginUri = loginUri;
        this.allowPaneluser = allowPaneluser;
    }

    /**
     * Gets the URI of the login page that a refused request is redirected to
     *
     * @return The login page URI
     */
    public String getLoginUri() {
        return this.loginUri;
    }

    /**
     * Checks a username and password
     *
     * @param user The username
     * @param pass The password, as the SHA-256 of the password in lowercase hex
     * @return {@code true} if the login is valid
     */
    public boolean isAuthorized(String user, String pass) {
        return (this.allowPaneluser && PanelUserHandler.checkLogin(user, pass)) || (user.equalsIgnoreCase(this.user) && Digest.secretEquals(pass, this.pass));
    }

    /**
     * Checks the given {@link HttpHeaders} for either an {@code Authorization Basic}, or a cookie named {@code panellogin}
     *
     * @param headers The {@link HttpHeaders} to check
     * @return The authorization string, still encoded with Base64, giving preference to {@code Authorization Basic}; {@code null} if neither is found
     */
    public static String getAuthorizationString(HttpHeaders headers) {
        String auth = headers.getFirst(HttpHeaders.AUTHORIZATION);

        if (auth != null && auth.startsWith("Basic ")) {
            auth = auth.substring(6);
        } else {
            Map<String, String> cookies = HttpServerPageHandler.parseCookies(headers);
            auth = cookies.getOrDefault("panellogin", null);
        }

        return auth;
    }

    /**
     * Checks if the given {@link HttpHeaders} have valid credentials
     * <p>
     * In order: a passkey session (when panel users are allowed and there is no {@code Authorization} header), then the
     * {@code Authorization Basic} header or the {@code panellogin} cookie, checked against the panel users when they are
     * allowed, else against the fixed username and password. When a panel user signs in, the {@link PanelUser} is put into
     * {@code attributes} under {@link HttpServerPageHandler#ATTR_AUTH_USER}
     *
     * @param headers The {@link HttpHeaders} of the request or websocket handshake
     * @param requestUri The raw request URI, including the query string; {@code null} for a websocket handshake
     * @param attributes The attributes of the request or websocket session, which receive the {@link PanelUser}
     * @return {@code true} if authorized; credentials that are not valid Base64 or have no colon are not authorized
     */
    public boolean isAuthorized(HttpHeaders headers, String requestUri, Map<String, Object> attributes) {
        // A session started by signing in with a passkey is used ahead of the panellogin cookie
        if (this.allowPaneluser && !headers.containsHeader(HttpHeaders.AUTHORIZATION)) {
            PanelSession session = PanelSessionManager.getSession(headers);
            PanelUser sessionUser = session == null ? null : session.getUser();

            if (sessionUser != null && PanelUserHandler.isUriAllowed(sessionUser, requestUri)) {
                attributes.put(HttpServerPageHandler.ATTR_AUTH_USER, sessionUser);
                return true;
            }
        }

        String auth = getAuthorizationString(headers);

        if (auth != null) {
            String userpass;

            try {
                userpass = new String(Base64.getDecoder().decode(auth));
            } catch (IllegalArgumentException ex) {
                return false;
            }

            int colon = userpass.indexOf(':');

            if (!userpass.isBlank() && colon >= 0) {
                if (this.allowPaneluser) {
                    PanelUser panelUser = PanelUserHandler.checkLoginAndGetUserB64(auth, requestUri);

                    if (panelUser != null) {
                        attributes.put(HttpServerPageHandler.ATTR_AUTH_USER, panelUser);
                        return true;
                    }
                }

                return userpass.substring(0, colon).equalsIgnoreCase(this.user) && Digest.secretEquals(userpass.substring(colon + 1), this.pass);
            }
        }

        return false;
    }

    /**
     * Calculates the hash code of this handler
     *
     * @return The hash code
     */
    @Override
    public int hashCode() {
        return Objects.hash(realm, user, pass, allowPaneluser, loginUri);
    }

    /**
     * Checks if another object is a handler with the same settings
     *
     * @param obj The other object
     * @return {@code true} if equal
     */
    @Override
    public boolean equals(Object obj) {
        if (this == obj)
            return true;
        if (obj == null)
            return false;
        if (getClass() != obj.getClass())
            return false;
        HttpBasicAuthenticationHandler other = (HttpBasicAuthenticationHandler) obj;
        return Objects.equals(realm, other.realm) && Objects.equals(user, other.user)
                && Objects.equals(pass, other.pass) && allowPaneluser == other.allowPaneluser
                && Objects.equals(loginUri, other.loginUri);
    }
}
