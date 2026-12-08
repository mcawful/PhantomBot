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

import java.nio.charset.Charset;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

import tv.phantombot.util.crypto.Digest;
import tv.phantombot.web.panel.user.PanelAuthenticationService;
import tv.phantombot.web.panel.user.PanelPathPolicy;
import tv.phantombot.web.panel.user.PanelUser;
import tv.phantombot.web.passkeys.PanelSession;
import tv.phantombot.web.passkeys.PanelSessionStore;
import tv.phantombot.web.passkeys.PasskeyService;
import tv.phantombot.web.security.auth.PanelPrincipal;
import tv.phantombot.web.security.auth.PanelPrincipal.Kind;
import tv.phantombot.web.server.HttpServerPageHandler;

/**
 * Checks the sign-in of a web request: the checks behind the web pages, the panel WebSocket handshake and the remote panel login
 * <p>
 * Each check reads the logins from {@link CredentialsService} when it runs, so a changed login applies at once. A check that does not
 * pass returns {@code null}; missing and wrong credentials are not told apart
 *
 * @author mcawful
 */
@Component
public final class PanelSignInService {

    /**
     * The cookie that can carry the same value as the {@code Authorization Basic} header
     */
    private static final String LOGIN_COOKIE = "panellogin";
    /**
     * Used when a request has no {@code webauth} query parameter
     */
    private static final List<String> NO_QUERY_TOKEN = List.of("");

    private final CredentialsService credentials;
    private final PanelAuthenticationService authentication;
    private final PanelSessionStore sessions;
    private final PasskeyService passkeys;

    /**
     * Constructor
     *
     * @param credentials the logins and tokens
     * @param authentication checks the passwords of the panel users
     * @param sessions the passkey sessions
     * @param passkeys finds the passkey session of the main login
     */
    PanelSignInService(CredentialsService credentials, PanelAuthenticationService authentication, PanelSessionStore sessions,
            PasskeyService passkeys) {
        this.credentials = credentials;
        this.authentication = authentication;
        this.sessions = sessions;
        this.passkeys = passkeys;
    }

    /**
     * Gets the login of a request, still encoded with Base64, from the {@code Authorization Basic} header or the {@code panellogin}
     * cookie
     *
     * @param headers the request headers
     * @return the login, giving preference to the header; {@code null} if neither is found
     */
    public static String authorizationString(HttpHeaders headers) {
        String auth = headers.getFirst(HttpHeaders.AUTHORIZATION);

        if (auth != null && auth.startsWith("Basic ")) {
            return auth.substring(6);
        }

        return HttpServerPageHandler.parseCookies(headers).getOrDefault(LOGIN_COOKIE, null);
    }

    /**
     * Signs in a request to the panel or the Song Requests player
     * <p>
     * In order: a passkey session, when the request has no {@code Authorization} header; a panel user's password; the panel login of
     * botlogin.txt. The panel users and the sessions must be allowed to open the path
     *
     * @param headers the request headers
     * @param requestUri the raw request URI, including the query string
     * @return who signed in; {@code null} if nobody did
     */
    public PanelPrincipal panel(HttpHeaders headers, String requestUri) {
        if (!headers.containsHeader(HttpHeaders.AUTHORIZATION)) {
            PanelSession session = this.sessions.find(headers);
            PanelUser user = session == null ? null : session.getUser();

            if (user != null && PanelPathPolicy.isAllowed(user, requestUri)) {
                return new PanelPrincipal(Kind.PASSKEY_SESSION, user);
            }
        }

        String[] login = login(headers);

        if (login == null) {
            return null;
        }

        PanelUser user = this.authentication.check(login[0], login[1], requestUri);

        if (user != null) {
            return new PanelPrincipal(Kind.PANEL_PASSWORD, user);
        }

        return this.mainLogin(login);
    }

    /**
     * Signs in a request with the panel login of botlogin.txt, as a fixed user name and password
     *
     * @param headers the request headers
     * @return who signed in; {@code null} if nobody did
     */
    public PanelPrincipal mainLogin(HttpHeaders headers) {
        String[] login = login(headers);
        return login == null ? null : this.mainLogin(login);
    }

    /**
     * Checks a login against the panel login of botlogin.txt
     *
     * @param login the user name and the SHA-256 of the password
     * @return who signed in; {@code null} if nobody did
     */
    private PanelPrincipal mainLogin(String[] login) {
        CredentialsService.Snapshot current = this.credentials.current();

        if (login[0].equalsIgnoreCase(current.panelUser()) && Digest.secretEquals(login[1], current.panelPasswordDigest())) {
            return new PanelPrincipal(Kind.MAIN_LOGIN_PASSWORD, null);
        }

        return null;
    }

    /**
     * Signs in a request with a passkey session of the main login
     *
     * @param headers the request headers
     * @return who signed in; {@code null} if nobody did
     */
    public PanelPrincipal mainLoginSession(HttpHeaders headers) {
        PanelUser user = this.passkeys.mainLoginSessionUser(headers);
        return user == null ? null : new PanelPrincipal(Kind.PASSKEY_SESSION, user);
    }

    /**
     * Signs in a request with the setup token
     *
     * @param headers the request headers
     * @param token the setup token, as read before the check
     * @return who signed in; {@code null} if nobody did
     */
    public PanelPrincipal setupToken(HttpHeaders headers, LoginToken token) {
        return matches(headers, token) ? new PanelPrincipal(Kind.SETUP_TOKEN, null) : null;
    }

    /**
     * Signs in a request with the broadcaster token
     *
     * @param headers the request headers
     * @param token the broadcaster token, as read before the check
     * @return who signed in; {@code null} if nobody did
     */
    public PanelPrincipal broadcasterToken(HttpHeaders headers, LoginToken token) {
        return matches(headers, token) ? new PanelPrincipal(Kind.BROADCASTER_TOKEN, null) : null;
    }

    /**
     * Signs in a request to the API: the bot's chat login in the {@code password} header, with or without {@code oauth:}, or the
     * {@code webauth} token in a header or the query
     *
     * @param headers the request headers
     * @param queryParameters the query parameters of the request
     * @return who signed in; {@code null} if nobody did
     */
    public PanelPrincipal api(HttpHeaders headers, Map<String, List<String>> queryParameters) {
        CredentialsService.Snapshot current = this.credentials.current();
        String password = headers.getFirst("password");

        if (current.apiPassword() != null
                && (Digest.secretEquals(password, current.apiPassword()) || Digest.secretEquals(password, "oauth:" + current.apiPassword()))) {
            return new PanelPrincipal(Kind.API_PASSWORD, null);
        }

        if (Digest.secretEquals(headers.getFirst("webauth"), current.webAuth())
                || Digest.secretEquals(queryParameters.getOrDefault("webauth", NO_QUERY_TOKEN).get(0), current.webAuth())) {
            return new PanelPrincipal(Kind.API_TOKEN, null);
        }

        return null;
    }

    /**
     * Finds the panel user who signs in a panel WebSocket handshake with a password, in the {@code Authorization Basic} header or the
     * {@code panellogin} cookie, and records the login
     *
     * @param headers the handshake headers
     * @return the panel user; {@code null} if nobody signed in
     */
    public PanelUser handshakeUser(HttpHeaders headers) {
        String[] login = login(headers);
        PanelUser user = login == null ? null : this.authentication.check(login[0], login[1], null);

        if (login != null) {
            tv.phantombot.console.debug.println("user=" + (user == null ? "null" : user.getUsername() + (user.isConfigUser() ? " (config)" : "")));
        }

        return user;
    }

    /**
     * Checks the login of a request against a login token
     *
     * @param headers the request headers
     * @param token the login token
     * @return {@code true} if they match
     */
    private static boolean matches(HttpHeaders headers, LoginToken token) {
        String[] login = login(headers);
        return login != null && token.matches(login[0], login[1]);
    }

    /**
     * Reads the login of a request from the {@code Authorization Basic} header or the {@code panellogin} cookie
     *
     * @param headers the request headers
     * @return the user name and the password, split at the first colon; {@code null} if there is none, it is not valid Base64, or it is
     * blank or has no colon
     */
    private static String[] login(HttpHeaders headers) {
        String auth = authorizationString(headers);

        if (auth == null) {
            return null;
        }

        String userpass;

        try {
            userpass = new String(Base64.getDecoder().decode(auth), Charset.defaultCharset());
        } catch (IllegalArgumentException ex) {
            return null;
        }

        int colon = userpass.indexOf(':');

        if (userpass.isBlank() || colon < 0) {
            return null;
        }

        return new String[] { userpass.substring(0, colon), userpass.substring(colon + 1) };
    }
}
