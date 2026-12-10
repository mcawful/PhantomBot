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
package tv.phantombot.web.server;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.URI;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.stubbing.Answer;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.server.WebFilterChainProxy;
import org.springframework.test.web.reactive.server.MockServerConfigurer;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.server.adapter.WebHttpHandlerBuilder;

import io.netty.handler.codec.http.HttpResponseStatus;
import tv.phantombot.config.CaselessProperties;
import tv.phantombot.web.WebSettings;
import tv.phantombot.web.security.CredentialsService;
import tv.phantombot.web.security.LoginToken;
import tv.phantombot.web.security.PanelSignInService;
import tv.phantombot.web.security.WebSecurityConfiguration;
import tv.phantombot.web.security.auth.PanelPrincipal;
import tv.phantombot.web.security.auth.PanelPrincipal.Kind;
import tv.phantombot.web.security.auth.SignInManagers;

/**
 * Sends requests through the assembled Spring Security chains, as the web server builds them, with one route registered for each chain
 * and the sign-in checks mocked: a request with the header {@code x-made-up-login} signs in, any other is refused
 * <p>
 * The route table test of the integration tests covers every real route on a running bot; this one shows which chain a refusal came from
 *
 * @author mcawful
 */
class SecurityChainsTest {

    private static final String LOGIN = "x-made-up-login";
    private static final LoginToken SETUP = new LoginToken("Token", "madeUpSetupDigest", "/panel/login/?message=setup");
    private static final LoginToken BROADCASTER = new LoginToken("broadcaster", "madeUpBroadcasterDigest", "/oauth/broadcaster/login");

    private final CredentialsService credentials = mock(CredentialsService.class);
    private final PanelSignInService signIn = mock(PanelSignInService.class);
    private AnnotationConfigApplicationContext context;
    private WebTestClient client;

    /**
     * Answers with a principal of the kind when the request has the login header
     *
     * @param kind the kind of sign-in
     * @return the answer
     */
    private static Answer<PanelPrincipal> signsIn(Kind kind) {
        return invocation -> ((HttpHeaders) invocation.getArgument(0)).containsHeader(LOGIN) ? new PanelPrincipal(kind, null) : null;
    }

    @BeforeEach
    void start() {
        when(this.credentials.setupToken()).thenReturn(SETUP);
        when(this.credentials.broadcasterToken()).thenReturn(BROADCASTER);
        when(this.credentials.rotateSetupToken(anyBoolean())).thenReturn("madeUpNewToken");
        when(this.signIn.panel(any(), any())).thenAnswer(signsIn(Kind.PANEL_PASSWORD));
        when(this.signIn.api(any(), any())).thenAnswer(signsIn(Kind.API_TOKEN));
        when(this.signIn.mainLogin(any())).thenAnswer(signsIn(Kind.MAIN_LOGIN_PASSWORD));
        when(this.signIn.broadcasterToken(any(), any())).thenAnswer(signsIn(Kind.BROADCASTER_TOKEN));
        CaselessProperties properties = mock(CaselessProperties.class);
        when(properties.getPropertyAsBoolean("allowpanelusertosetup", true)).thenReturn(true);

        WebHandlerRegistry registry = new WebHandlerRegistry();
        for (String path : new String[] { "/presence", "/panel", "/dbquery", "/setup", "/oauth" }) {
            SignInChain chain = switch (path) {
                case "/panel" -> SignInChain.PANEL;
                case "/dbquery" -> SignInChain.API;
                case "/setup" -> SignInChain.SETUP;
                case "/oauth" -> SignInChain.OAUTH;
                default -> SignInChain.OPEN;
            };
            registry.registerHttpHandler(path, chain, (exchange, body) -> HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK,
                    chain.name()));
        }

        this.context = new AnnotationConfigApplicationContext();
        this.context.registerBean(CredentialsService.class, () -> this.credentials);
        this.context.registerBean(PanelSignInService.class, () -> this.signIn);
        this.context.registerBean(WebSettings.class, () -> new WebSettings(properties));
        this.context.registerBean(WebHandlerRegistry.class, () -> registry);
        this.context.register(SignInManagers.class, WebSecurityConfiguration.class);
        this.context.refresh();

        WebFilterChainProxy security = this.context.getBean(WebFilterChainProxy.class);
        this.client = WebTestClient.bindToWebHandler(new HttpServerPageHandler(registry, null)).webFilter(security)
                .apply(new MockServerConfigurer() {
                    @Override
                    public void beforeServerCreated(WebHttpHandlerBuilder builder) {
                        builder.exceptionHandler(new PbErrorWebExceptionHandler());
                    }
                }).build();
    }

    @AfterEach
    void stop() {
        this.context.close();
    }

    /**
     * Sends a request
     *
     * @param method the method
     * @param path the path, sent as it is
     * @param signedIn whether to add the login header
     * @return the response
     */
    private WebTestClient.ResponseSpec send(HttpMethod method, String path, boolean signedIn) {
        WebTestClient.RequestBodySpec request = this.client.method(method).uri(URI.create(path));
        if (signedIn) {
            request.header(LOGIN, "1");
        }
        return request.exchange();
    }

    /**
     * Checks a {@code 303 See Other} to a login page
     *
     * @param response the response
     * @param loginUri the start of the login page address
     */
    private static void redirectsTo(WebTestClient.ResponseSpec response, String loginUri) {
        response.expectStatus().isEqualTo(303).expectHeader().value(HttpHeaders.LOCATION,
                location -> assertTrue(location.startsWith(loginUri) && location.contains("kickback="), location));
    }

    /**
     * An open route answers without a sign-in, and does not ask for one
     */
    @Test
    void openRouteNeedsNoSignIn() {
        this.send(HttpMethod.GET, "/presence", false).expectStatus().isOk().expectBody(String.class).isEqualTo("OPEN");
        verify(this.signIn, never()).panel(any(), any());
    }

    /**
     * The panel chain sends a request without a sign-in to the login page, for every method, and lets a signed-in one through
     */
    @Test
    void panelRedirectsToTheLoginPage() {
        for (HttpMethod method : new HttpMethod[] { HttpMethod.GET, HttpMethod.HEAD, HttpMethod.POST, HttpMethod.OPTIONS }) {
            redirectsTo(this.send(method, "/panel/", false), "/panel/login/");
        }
        this.send(HttpMethod.GET, "/panel/", true).expectStatus().isOk().expectBody(String.class).isEqualTo("PANEL");
    }

    /**
     * The API chain answers {@code 401} without a sign-in
     */
    @Test
    void apiAnswersUnauthorized() {
        this.send(HttpMethod.GET, "/dbquery?table=x", false).expectStatus().isUnauthorized();
        this.send(HttpMethod.GET, "/dbquery?table=x", true).expectStatus().isOk().expectBody(String.class).isEqualTo("API");
    }

    /**
     * The Bot Setup chain makes a new setup token and sends a request without a sign-in to the setup login page; the main login gets in
     */
    @Test
    void setupRotatesTheSetupToken() {
        redirectsTo(this.send(HttpMethod.GET, "/setup/", false), "/panel/login/?message=setup&");
        verify(this.credentials).rotateSetupToken(false);
        this.send(HttpMethod.GET, "/setup/", true).expectStatus().isOk().expectBody(String.class).isEqualTo("SETUP");
    }

    /**
     * The OAuth chain sends the broadcaster page to its own login page and the rest to the panel login page
     */
    @Test
    void oauthChoosesTheLoginByPage() {
        redirectsTo(this.send(HttpMethod.GET, "/oauth/", false), "/panel/login/");
        redirectsTo(this.send(HttpMethod.GET, "/oauth/broadcaster", false), "/oauth/broadcaster/login");
        this.send(HttpMethod.GET, "/oauth/", true).expectStatus().isOk().expectBody(String.class).isEqualTo("OAUTH");
        this.send(HttpMethod.GET, "/oauth/broadcaster", true).expectStatus().isOk();
    }

    /**
     * Spring Security's firewall refuses a path with a semicolon or an encoded dot segment before any chain checks a sign-in
     */
    @Test
    void firewallRefusesOddPaths() {
        this.send(HttpMethod.GET, "/panel/;x=y", true).expectStatus().isBadRequest();
        this.send(HttpMethod.GET, "/panel/%2e%2e/setup/", true).expectStatus().isBadRequest();
        verify(this.signIn, never()).panel(any(), any());
    }
}
