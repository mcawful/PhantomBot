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

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.server.ServerAuthenticationEntryPoint;
import org.springframework.security.web.server.WebFilterExchange;
import org.springframework.security.web.server.authentication.ServerAuthenticationFailureHandler;
import org.springframework.security.web.server.authorization.ServerAccessDeniedHandler;
import org.springframework.web.server.ServerWebExchange;

import io.netty.handler.codec.http.HttpResponseStatus;
import reactor.core.publisher.Mono;
import tv.phantombot.web.security.CredentialsService;
import tv.phantombot.web.server.HttpServerPageHandler;
import tv.phantombot.web.server.PbHttpException;

/**
 * The answer to a request that a security chain refuses. The same answer is sent when the sign-in check fails, and in the cases where
 * Spring Security would answer by itself, so missing and wrong credentials, and every other refusal, look the same
 *
 * @author mcawful
 */
public final class SignInRefusal implements ServerAuthenticationEntryPoint, ServerAuthenticationFailureHandler, ServerAccessDeniedHandler {

    /**
     * The login page used when a refusal names none
     */
    static final String DEFAULT_LOGIN_URI = "/panel/login/";
    private final Response response;

    /**
     * Constructor
     *
     * @param response sends the answer
     */
    private SignInRefusal(Response response) {
        this.response = response;
    }

    /**
     * Redirects to the login page with {@code 303 See Other}, adding the request URI as the {@code kickback} parameter
     *
     * @return the refusal
     */
    public static SignInRefusal loginRedirect() {
        return new SignInRefusal((exchange, refused) -> redirectToLogin(exchange, refused != null && refused.getLoginUri() != null
                ? refused.getLoginUri() : DEFAULT_LOGIN_URI));
    }

    /**
     * Answers {@code 401 Unauthorized}, without a {@code WWW-Authenticate} header
     *
     * @return the refusal
     */
    public static SignInRefusal unauthorized() {
        return new SignInRefusal((exchange, refused) -> Mono.error(new PbHttpException(HttpResponseStatus.UNAUTHORIZED)));
    }

    /**
     * Replaces the setup token, prints the new one in the console, and redirects to the login page of the token that was checked
     *
     * @param credentialsProvider provides the setup token
     * @return the refusal
     */
    public static SignInRefusal setupToken(ObjectProvider<CredentialsService> credentialsProvider) {
        return new SignInRefusal((exchange, refused) -> {
            CredentialsService credentials = credentialsProvider.getObject();
            String loginUri = refused != null && refused.getLoginUri() != null ? refused.getLoginUri() : credentials.setupToken().loginUri();
            String token = credentials.rotateSetupToken(refused != null && refused.isPanelLoginRefused());

            tv.phantombot.console.out.println();
            tv.phantombot.console.out.println("User for Setup Login: Token");
            tv.phantombot.console.out.println("Password for Setup Login: " + token);
            tv.phantombot.console.out.println();

            return redirectToLogin(exchange, loginUri);
        });
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Mono<Void> commence(ServerWebExchange exchange, AuthenticationException ex) {
        return this.response.send(exchange, ex instanceof SignInRefusedException refused ? refused : null);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Mono<Void> onAuthenticationFailure(WebFilterExchange webFilterExchange, AuthenticationException exception) {
        return this.commence(webFilterExchange.getExchange(), exception);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Mono<Void> handle(ServerWebExchange exchange, AccessDeniedException denied) {
        return this.response.send(exchange, null);
    }

    /**
     * Redirects to a login page with {@code 303 See Other}, adding the request URI as the {@code kickback} parameter
     *
     * @param exchange the exchange
     * @param loginUri the login page
     * @return completes when the response has been sent
     */
    private static Mono<Void> redirectToLogin(ServerWebExchange exchange, String loginUri) {
        tv.phantombot.console.debug.println("303 " + exchange.getRequest().getMethod().name() + ": " + HttpServerPageHandler.decodedPath(exchange));
        return HttpServerPageHandler.sendRedirect(exchange, HttpResponseStatus.SEE_OTHER, loginUri + (loginUri.contains("?") ? "&" : "?") + "kickback="
                + URLEncoder.encode(HttpServerPageHandler.rawUri(exchange), StandardCharsets.UTF_8), null);
    }

    /**
     * Sends the answer to a refused request
     */
    @FunctionalInterface
    private interface Response {

        /**
         * Sends the answer
         *
         * @param exchange the exchange
         * @param refused the refusal of the sign-in check; {@code null} if the request was refused before or after it
         * @return completes when the answer has been sent
         */
        Mono<Void> send(ServerWebExchange exchange, SignInRefusedException refused);
    }
}
