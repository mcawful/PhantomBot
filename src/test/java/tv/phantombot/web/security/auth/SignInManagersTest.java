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
package tv.phantombot.web.security.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.authentication.ReactiveAuthenticationManager;
import org.springframework.security.core.Authentication;

import io.netty.handler.codec.http.HttpResponseStatus;
import tv.phantombot.config.CaselessProperties;
import tv.phantombot.web.WebSettings;
import tv.phantombot.web.panel.user.PanelUser;
import tv.phantombot.web.security.CredentialsService;
import tv.phantombot.web.security.LoginToken;
import tv.phantombot.web.security.PanelSignInService;
import tv.phantombot.web.security.auth.PanelPrincipal.Kind;
import tv.phantombot.web.server.PbHttpException;

/**
 * Checks the managers of the security chains: what each takes, in which order, what a refusal carries, and that a check never completes
 * empty
 *
 * @author mcawful
 */
class SignInManagersTest {

    private static final LoginToken SETUP = new LoginToken("Token", "madeUpSetupDigest", "/panel/login/?message=setup");
    private static final LoginToken BROADCASTER = new LoginToken("broadcaster", "madeUpBroadcasterDigest", "/panel/login");
    private static final PanelPrincipal MAIN = new PanelPrincipal(Kind.MAIN_LOGIN_PASSWORD, null);
    private static final PanelPrincipal TOKEN = new PanelPrincipal(Kind.SETUP_TOKEN, null);

    private PanelSignInService signIn;
    private CaselessProperties properties;
    private SignInManagers managers;
    private HttpHeaders headers;
    private PanelPrincipal session;

    @BeforeEach
    void setUp() {
        CredentialsService credentials = mock(CredentialsService.class);
        when(credentials.setupToken()).thenReturn(SETUP);
        when(credentials.broadcasterToken()).thenReturn(BROADCASTER);
        this.signIn = mock(PanelSignInService.class);
        this.properties = mock(CaselessProperties.class);
        when(this.properties.getPropertyAsBoolean("allowpanelusertosetup", true)).thenReturn(true);
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("credentials", credentials);
        beans.addBean("signIn", this.signIn);
        this.managers = new SignInManagers(beans.getBeanProvider(CredentialsService.class), beans.getBeanProvider(PanelSignInService.class),
                new WebSettings(this.properties));
        this.headers = new HttpHeaders();
        this.headers.add("x-test", "1");
        this.session = new PanelPrincipal(Kind.PASSKEY_SESSION, mock(PanelUser.class));
    }

    private Authentication run(ReactiveAuthenticationManager manager, String requestUri) {
        return manager.authenticate(new PanelAuthentication(new SignInRequest("GET", "/x", requestUri, this.headers))).block();
    }

    private SignInRefusedException refused(ReactiveAuthenticationManager manager, String requestUri) {
        return assertThrows(SignInRefusedException.class, () -> this.run(manager, requestUri));
    }

    private ReactiveAuthenticationManager oauth(String path) {
        return this.managers.oauth().resolve(MockServerWebExchange.from(MockServerHttpRequest.get(path))).block();
    }

    /**
     * The panel check passes the headers and the raw URI on; a sign-in becomes an authenticated token and nobody signing in a refusal
     * with the default login page
     */
    @Test
    void panelSignsInOrRefuses() {
        when(this.signIn.panel(this.headers, "/panel/?a=b")).thenReturn(this.session);

        Authentication authentication = this.run(this.managers.panel(), "/panel/?a=b");
        assertTrue(authentication.isAuthenticated());
        assertSame(this.session, authentication.getPrincipal());

        SignInRefusedException refused = this.refused(this.managers.panel(), "/panel/other");
        assertNull(refused.getLoginUri());
        assertFalse(refused.isPanelLoginRefused());
    }

    /**
     * The API check reads the {@code webauth} parameter from the raw URI
     */
    @Test
    void apiReadsTheQuery() {
        when(this.signIn.api(this.headers, Map.of("webauth", List.of("madeUpRw1")))).thenReturn(new PanelPrincipal(Kind.API_TOKEN, null));

        assertEquals(Kind.API_TOKEN, ((PanelPrincipal) this.run(this.managers.api(), "/dbquery?webauth=madeUpRw1").getPrincipal()).kind());
        this.refused(this.managers.api(), "/dbquery");
    }

    /**
     * The Bot Setup check takes the main login, then its passkey session, when {@code allowpanelusertosetup} allows them; else the setup
     * token. A refusal names the login page of the setup token it checked, and whether a panel login was refused
     */
    @Test
    void setupTakesThePanelLoginOrTheToken() {
        when(this.signIn.mainLogin(this.headers)).thenReturn(MAIN);
        assertSame(MAIN, this.run(this.managers.setup(), "/setup/").getPrincipal());
        verify(this.signIn, never()).mainLoginSession(any());

        when(this.signIn.mainLogin(this.headers)).thenReturn(null);
        when(this.signIn.mainLoginSession(this.headers)).thenReturn(this.session);
        assertSame(this.session, this.run(this.managers.setup(), "/setup/").getPrincipal());

        when(this.properties.getPropertyAsBoolean("allowpanelusertosetup", true)).thenReturn(false);
        SignInRefusedException refused = this.refused(this.managers.setup(), "/setup/");
        assertEquals(SETUP.loginUri(), refused.getLoginUri());
        assertTrue(refused.isPanelLoginRefused());

        when(this.signIn.setupToken(this.headers, SETUP)).thenReturn(TOKEN);
        assertSame(TOKEN, this.run(this.managers.setup(), "/setup/").getPrincipal());

        when(this.signIn.setupToken(this.headers, SETUP)).thenReturn(null);
        when(this.signIn.mainLoginSession(this.headers)).thenReturn(null);
        assertFalse(this.refused(this.managers.setup(), "/setup/").isPanelLoginRefused());
    }

    /**
     * {@code /oauth/broadcaster} takes the broadcaster token only, and its refusal names that token's login page; the other OAuth pages
     * take the setup token, the passkey session of the main login, then the main login, and refuse with the default login page
     */
    @Test
    void oauthPicksTheCheckByPath() {
        when(this.signIn.setupToken(this.headers, SETUP)).thenReturn(TOKEN);
        when(this.signIn.mainLogin(this.headers)).thenReturn(MAIN);
        assertEquals(BROADCASTER.loginUri(), this.refused(this.oauth("/oauth/broadcaster?code=x"), "/oauth/broadcaster?code=x").getLoginUri());

        PanelPrincipal broadcaster = new PanelPrincipal(Kind.BROADCASTER_TOKEN, null);
        when(this.signIn.broadcasterToken(this.headers, BROADCASTER)).thenReturn(broadcaster);
        assertSame(broadcaster, this.run(this.oauth("/oauth/broadcaster"), "/oauth/broadcaster").getPrincipal());

        ReactiveAuthenticationManager oauth = this.oauth("/oauth/");
        assertSame(TOKEN, this.run(oauth, "/oauth/").getPrincipal());
        when(this.signIn.setupToken(this.headers, SETUP)).thenReturn(null);
        when(this.signIn.mainLoginSession(this.headers)).thenReturn(this.session);
        assertSame(this.session, this.run(oauth, "/oauth/").getPrincipal());
        when(this.signIn.mainLoginSession(this.headers)).thenReturn(null);
        assertSame(MAIN, this.run(oauth, "/oauth/").getPrincipal());
        when(this.signIn.mainLogin(this.headers)).thenReturn(null);
        assertNull(this.refused(oauth, "/oauth/").getLoginUri());
        verify(this.signIn, never()).broadcasterToken(this.headers, SETUP);
    }

    /**
     * A check runs on the bounded elastic scheduler; one that fails with an exception becomes {@code 500 Internal Server Error}
     */
    @Test
    void runsOnBoundedElasticAndTurnsExceptionsInto500() {
        AtomicReference<String> thread = new AtomicReference<>();
        ReactiveAuthenticationManager manager = SignInManagers.manager(request -> {
            thread.set(Thread.currentThread().getName());
            throw new IllegalStateException("madeUp failure");
        });

        PbHttpException ex = assertThrows(PbHttpException.class, () -> this.run(manager, "/panel/"));
        assertEquals(HttpResponseStatus.INTERNAL_SERVER_ERROR, ex.status());
        assertTrue(thread.get().startsWith("boundedElastic"), thread.get());
    }
}
