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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.web.server.WebFilterExchange;

import io.netty.handler.codec.http.HttpResponseStatus;
import reactor.core.publisher.Mono;
import tv.phantombot.web.security.CredentialsService;
import tv.phantombot.web.security.LoginToken;
import tv.phantombot.web.server.PbHttpException;

/**
 * Checks the answers to refused requests: the redirect to the login page with the {@code kickback} parameter, {@code 401} without
 * {@code WWW-Authenticate}, and the new setup token
 *
 * @author mcawful
 */
class SignInRefusalTest {

    private static MockServerWebExchange get(String path) {
        return MockServerWebExchange.from(MockServerHttpRequest.get(path));
    }

    private static String location(MockServerWebExchange exchange) {
        assertEquals(HttpStatus.SEE_OTHER, exchange.getResponse().getStatusCode());
        return exchange.getResponse().getHeaders().getFirst(HttpHeaders.LOCATION);
    }

    /**
     * The redirect goes to the login page the refusal names, or the default one, with the raw request URI as the {@code kickback}
     * parameter; failures, missing sign-ins and denied requests get the same answer
     */
    @Test
    void redirectsToTheLoginPage() {
        SignInRefusal refusal = SignInRefusal.loginRedirect();

        MockServerWebExchange exchange = get("/panel/x?a=b");
        refusal.onAuthenticationFailure(new WebFilterExchange(exchange, e -> Mono.empty()), new SignInRefusedException(null, false)).block();
        assertEquals("/panel/login/?kickback=%2Fpanel%2Fx%3Fa%3Db", location(exchange));

        exchange = get("/oauth/broadcaster");
        refusal.commence(exchange, new SignInRefusedException("/panel/login", false)).block();
        assertEquals("/panel/login?kickback=%2Foauth%2Fbroadcaster", location(exchange));

        exchange = get("/panel/");
        refusal.commence(exchange, new BadCredentialsException("other")).block();
        assertEquals("/panel/login/?kickback=%2Fpanel%2F", location(exchange));

        exchange = get("/panel/");
        refusal.handle(exchange, new AccessDeniedException("denied")).block();
        assertEquals("/panel/login/?kickback=%2Fpanel%2F", location(exchange));
    }

    /**
     * The API answers {@code 401 Unauthorized} through the error handler, without a {@code WWW-Authenticate} header
     */
    @Test
    void answers401() {
        MockServerWebExchange exchange = get("/dbquery");
        PbHttpException ex = assertThrows(PbHttpException.class,
                () -> SignInRefusal.unauthorized().commence(exchange, new SignInRefusedException(null, false)).block());

        assertEquals(HttpResponseStatus.UNAUTHORIZED, ex.status());
        assertFalse(exchange.getResponse().getHeaders().containsHeader(HttpHeaders.WWW_AUTHENTICATE));
    }

    /**
     * A refused Bot Setup request replaces the setup token, saying whether a panel login was refused, and goes to the login page of the
     * token that was checked; a request refused outside the check uses the current token's page
     */
    @Test
    void replacesTheSetupToken() {
        CredentialsService credentials = mock(CredentialsService.class);
        when(credentials.setupToken()).thenReturn(new LoginToken("Token", "madeUpDigest", "/panel/login/?message=current"));
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("credentials", credentials);
        SignInRefusal refusal = SignInRefusal.setupToken(beans.getBeanProvider(CredentialsService.class));

        MockServerWebExchange exchange = get("/setup/");
        refusal.commence(exchange, new SignInRefusedException("/panel/login/?message=checked", true)).block();
        assertEquals("/panel/login/?message=checked&kickback=%2Fsetup%2F", location(exchange));
        verify(credentials).rotateSetupToken(true);

        exchange = get("/setup/");
        refusal.commence(exchange, new BadCredentialsException("other")).block();
        assertEquals("/panel/login/?message=current&kickback=%2Fsetup%2F", location(exchange));
        verify(credentials).rotateSetupToken(false);
    }
}
