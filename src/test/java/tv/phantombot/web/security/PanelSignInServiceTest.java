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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.http.HttpHeaders;

import tv.phantombot.config.CaselessProperties;
import tv.phantombot.util.crypto.Digest;
import tv.phantombot.web.panel.user.ConfigLogins;
import tv.phantombot.web.panel.user.PanelAuthenticationService;
import tv.phantombot.web.panel.user.PanelUser;
import tv.phantombot.web.passkeys.PanelSession;
import tv.phantombot.web.passkeys.PanelSessionStore;
import tv.phantombot.web.passkeys.PasskeyService;
import tv.phantombot.web.security.auth.PanelPrincipal;
import tv.phantombot.web.security.auth.PanelPrincipal.Kind;

/**
 * Checks the order and the rules of the sign-in checks in {@link PanelSignInService}
 *
 * @author mcawful
 */
class PanelSignInServiceTest {

    private static final String[] KEYS = { "paneluser", "panelpassword", "webauth", "webauthro", "oauth" };

    private CredentialsService credentials;
    private PanelAuthenticationService authentication;
    private PanelSessionStore sessions;
    private PasskeyService passkeys;
    private PanelSignInService signIn;
    private PanelUser bob;

    @BeforeEach
    void setUp() {
        CaselessProperties.instance().setProperty("paneluser", "admin");
        CaselessProperties.instance().setProperty("panelpassword", "madeUpPass1");
        CaselessProperties.instance().setProperty("webauth", "madeUpRw1");
        CaselessProperties.instance().setProperty("webauthro", "madeUpRo1");
        CaselessProperties.instance().setProperty("oauth", "oauth:madeupchat1");
        this.credentials = new CredentialsService(CaselessProperties.instance(), new StaticListableBeanFactory().getBeanProvider(ConfigLogins.class));
        this.authentication = mock(PanelAuthenticationService.class);
        this.sessions = mock(PanelSessionStore.class);
        this.passkeys = mock(PasskeyService.class);
        this.signIn = new PanelSignInService(this.credentials, this.authentication, this.sessions, this.passkeys);
        this.bob = mock(PanelUser.class);
        when(this.bob.getPermission()).thenReturn(Map.of());
    }

    @AfterEach
    void removeSettings() {
        for (String key : KEYS) {
            CaselessProperties.instance().remove(key);
        }
    }

    private static HttpHeaders header(String name, String value) {
        HttpHeaders headers = new HttpHeaders();
        headers.add(name, value);
        return headers;
    }

    private static String base64(String userpass) {
        return Base64.getEncoder().encodeToString(userpass.getBytes(StandardCharsets.UTF_8));
    }

    private static HttpHeaders basic(String user, String password) {
        return header(HttpHeaders.AUTHORIZATION, "Basic " + base64(user + ":" + password));
    }

    private static HttpHeaders cookie(String user, String password) {
        return header(HttpHeaders.COOKIE, "panellogin=" + base64(user + ":" + password));
    }

    private void giveSession(PanelUser user) {
        PanelSession session = mock(PanelSession.class);
        when(session.getUser()).thenReturn(user);
        when(this.sessions.find(any())).thenReturn(session);
    }

    /**
     * A passkey session signs in a request without an {@code Authorization} header, when its user may open the path
     */
    @Test
    void panelTakesASession() {
        this.giveSession(this.bob);

        PanelPrincipal principal = this.signIn.panel(header(HttpHeaders.COOKIE, "pbpanelsession=madeUpSession"), "/panel/");
        assertEquals(Kind.PASSKEY_SESSION, principal.kind());
        assertSame(this.bob, principal.user());
        assertNull(this.signIn.panel(header(HttpHeaders.COOKIE, "pbpanelsession=madeUpSession"), "/ytplayer/"));
        verify(this.authentication, never()).check(anyString(), anyString(), any());
    }

    /**
     * With an {@code Authorization} header the session is not looked at, even when the header does not sign in
     */
    @Test
    void panelIgnoresTheSessionWithAnAuthorizationHeader() {
        this.giveSession(this.bob);

        assertNull(this.signIn.panel(basic("bob", "wrong"), "/panel/"));
        verify(this.sessions, never()).find(any());
    }

    /**
     * A panel user's password signs in first, with the path rule; the panel login of botlogin.txt is checked after it, as a fixed pair,
     * with the user name in any case. The cookie works as the header does
     */
    @Test
    void panelTakesAPanelUserThenTheMainLogin() {
        String digest = Digest.sha256("madeUpBob1");
        when(this.authentication.check("bob", digest, "/panel/")).thenReturn(this.bob);

        PanelPrincipal principal = this.signIn.panel(basic("bob", digest), "/panel/");
        assertEquals(Kind.PANEL_PASSWORD, principal.kind());
        assertSame(this.bob, principal.user());
        assertSame(this.bob, this.signIn.panel(cookie("bob", digest), "/panel/").user());

        String password = Digest.sha256("madeUpPass1");
        assertEquals(new PanelPrincipal(Kind.MAIN_LOGIN_PASSWORD, null), this.signIn.panel(basic("admin", password), "/panel/"));
        assertEquals(new PanelPrincipal(Kind.MAIN_LOGIN_PASSWORD, null), this.signIn.panel(cookie("ADMIN", password), "/panel/"));
        verify(this.authentication).check("admin", password, "/panel/");
        assertNull(this.signIn.panel(basic("admin", "madeUpPass1"), "/panel/"));
        assertNull(this.signIn.panel(new HttpHeaders(), "/panel/"));
    }

    /**
     * A login that is not valid Base64, is blank or has no colon signs in nobody and is not checked against the users
     *
     * @param value the login, as sent
     */
    @ParameterizedTest
    @ValueSource(strings = { "not base64!", "ICAg", "YWRtaW4=" })
    void refusesMalformedLogins(String value) {
        HttpHeaders headers = header(HttpHeaders.AUTHORIZATION, "Basic " + value);

        assertNull(this.signIn.panel(headers, "/panel/"));
        assertNull(this.signIn.mainLogin(headers));
        assertNull(this.signIn.setupToken(headers, this.credentials.setupToken()));
        assertNull(this.signIn.handshakeUser(headers));
        verify(this.authentication, never()).check(anyString(), anyString(), any());
    }

    /**
     * The main login of the Bot Setup and OAuth pages takes only the fixed pair: no session and no panel user
     */
    @Test
    void mainLoginTakesOnlyTheFixedPair() {
        this.giveSession(this.bob);

        assertEquals(Kind.MAIN_LOGIN_PASSWORD, this.signIn.mainLogin(basic("Admin", Digest.sha256("madeUpPass1"))).kind());
        assertNull(this.signIn.mainLogin(basic("admin", Digest.sha256("wrong"))));
        assertNull(this.signIn.mainLogin(header(HttpHeaders.COOKIE, "pbpanelsession=madeUpSession")));
        verify(this.authentication, never()).check(anyString(), anyString(), any());
        verify(this.sessions, never()).find(any());
    }

    /**
     * A passkey session of the main login signs in as that user
     */
    @Test
    void mainLoginSessionTakesThePasskeySession() {
        HttpHeaders headers = header(HttpHeaders.COOKIE, "pbpanelsession=madeUpSession");
        assertNull(this.signIn.mainLoginSession(headers));

        when(this.passkeys.mainLoginSessionUser(headers)).thenReturn(this.bob);
        assertEquals(new PanelPrincipal(Kind.PASSKEY_SESSION, this.bob), this.signIn.mainLoginSession(headers));
    }

    /**
     * The setup and broadcaster tokens are checked against the login they are given, by the digest of the token
     */
    @Test
    void checksTheTokens() {
        LoginToken oldSetup = this.credentials.setupToken();
        String setup = this.credentials.rotateSetupToken(false);
        LoginToken newSetup = this.credentials.setupToken();

        assertEquals(new PanelPrincipal(Kind.SETUP_TOKEN, null), this.signIn.setupToken(basic("token", Digest.sha256(setup)), newSetup));
        assertEquals(Kind.SETUP_TOKEN, this.signIn.setupToken(cookie("Token", Digest.sha256(setup)), newSetup).kind());
        assertNull(this.signIn.setupToken(basic("Token", setup), newSetup));
        assertNull(this.signIn.setupToken(basic("Token", Digest.sha256(setup)), oldSetup));

        String broadcaster = this.credentials.rotateBroadcasterToken();
        LoginToken token = this.credentials.broadcasterToken();
        assertEquals(new PanelPrincipal(Kind.BROADCASTER_TOKEN, null), this.signIn.broadcasterToken(basic("Broadcaster", Digest.sha256(broadcaster)), token));
        assertNull(this.signIn.broadcasterToken(basic("Token", Digest.sha256(setup)), token));
        assertNull(this.signIn.setupToken(basic("broadcaster", Digest.sha256(broadcaster)), newSetup));
    }

    /**
     * The API takes the {@code webauth} token in a header or the query, or the chat login in the {@code password} header, with or without
     * {@code oauth:}; the read-only token and the panel login do not sign in
     */
    @Test
    void apiTakesTheTokenOrTheChatLogin() {
        Map<String, List<String>> noQuery = Map.of();

        assertEquals(Kind.API_TOKEN, this.signIn.api(header("webauth", "madeUpRw1"), noQuery).kind());
        assertEquals(Kind.API_TOKEN, this.signIn.api(new HttpHeaders(), Map.of("webauth", List.of("madeUpRw1", "x"))).kind());
        assertEquals(Kind.API_PASSWORD, this.signIn.api(header("password", "madeupchat1"), noQuery).kind());
        assertEquals(Kind.API_PASSWORD, this.signIn.api(header("password", "oauth:madeupchat1"), noQuery).kind());
        assertNull(this.signIn.api(header("webauth", "madeUpRo1"), noQuery));
        assertNull(this.signIn.api(new HttpHeaders(), Map.of("webauth", List.of("x", "madeUpRw1"))));
        assertNull(this.signIn.api(basic("admin", Digest.sha256("madeUpPass1")), noQuery));
        assertNull(this.signIn.api(new HttpHeaders(), noQuery));
    }

    /**
     * Without a chat login no password is accepted, not even an empty one, while the token still is
     *
     * @param password the {@code password} header
     */
    @ParameterizedTest
    @ValueSource(strings = { "", "oauth:", " ", "null", "oauth:null" })
    void apiTakesNoPasswordWithoutAChatLogin(String password) {
        CaselessProperties.instance().setProperty("oauth", "oauth:");
        this.credentials.rebuild();

        assertNull(this.signIn.api(header("password", password), Map.of()));
        assertEquals(Kind.API_TOKEN, this.signIn.api(header("webauth", "madeUpRw1"), Map.of()).kind());
    }

    /**
     * A panel WebSocket handshake checks the password once, without the path rule, so the login is recorded once
     */
    @Test
    void handshakeChecksThePasswordOnce() {
        String digest = Digest.sha256("madeUpBob1");
        when(this.authentication.check("bob", digest, null)).thenReturn(this.bob);

        assertSame(this.bob, this.signIn.handshakeUser(cookie("bob", digest)));
        verify(this.authentication, times(1)).check("bob", digest, null);
        assertNull(this.signIn.handshakeUser(basic("admin", Digest.sha256("madeUpPass1"))));
        assertNull(this.signIn.handshakeUser(new HttpHeaders()));
    }

    /**
     * The login is read from the {@code Authorization Basic} header first, then the {@code panellogin} cookie, also when the header is
     * not Basic
     */
    @Test
    void readsTheHeaderBeforeTheCookie() {
        HttpHeaders headers = basic("a", "b");
        headers.add(HttpHeaders.COOKIE, "panellogin=" + base64("c:d"));

        assertEquals(base64("a:b"), PanelSignInService.authorizationString(headers));
        assertEquals(base64("c:d"), PanelSignInService.authorizationString(header(HttpHeaders.COOKIE, "panellogin=" + base64("c:d"))));
        HttpHeaders bearer = header(HttpHeaders.AUTHORIZATION, "Bearer x");
        bearer.add(HttpHeaders.COOKIE, "panellogin=" + base64("c:d"));
        assertEquals(base64("c:d"), PanelSignInService.authorizationString(bearer));
        assertNull(PanelSignInService.authorizationString(new HttpHeaders()));
    }
}
