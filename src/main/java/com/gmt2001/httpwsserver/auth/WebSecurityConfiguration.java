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

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.ReactiveAuthenticationManager;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.SecurityWebFiltersOrder;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.authentication.AuthenticationWebFilter;
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository;
import org.springframework.security.web.server.savedrequest.NoOpServerRequestCache;
import org.springframework.security.web.server.util.matcher.ServerWebExchangeMatcher;
import org.springframework.web.server.ServerWebExchange;

import com.gmt2001.httpwsserver.HttpServerPageHandler;
import com.mcawful.PanelPasskeyHandler;

import io.netty.handler.codec.http.HttpResponseStatus;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import tv.phantombot.CaselessProperties;
import tv.phantombot.PhantomBot;
import tv.phantombot.httpserver.HTTPAuthenticatedHandler;
import tv.phantombot.httpserver.HTTPOAuthHandler;
import tv.phantombot.httpserver.HTTPPanelAndYTHandler;
import tv.phantombot.httpserver.HttpSetupHandler;
import tv.phantombot.panel.PanelUser.PanelUser;

/**
 * Decides which HTTP requests may reach their handler
 * <p>
 * A request goes to the handler registered for the longest prefix of its decoded path
 * ({@link HttpServerPageHandler#handlerKey(ServerWebExchange)}), and the chains below pick the check with the same lookup, so the check always
 * belongs to the handler that answers. In order:
 * <ol>
 * <li>{@code /panel}, {@code /ytplayer}: the panel login of botlogin.txt, a panel user, or a passkey session; a refused request is redirected to
 * the login page</li>
 * <li>{@code /authcheck}, {@code /dbquery}, {@code /games}, {@code /get-lang}, {@code /inistore}, {@code /lang}, {@code /logs}: the
 * {@code webauth} token or the bot's OAuth password; a refused request gets {@code 401 Unauthorized}</li>
 * <li>{@code /setup}: the main panel login or its passkey session, or the setup token printed in the console; a refused request gets a new token,
 * printed in the console, and is redirected to the login page</li>
 * <li>{@code /oauth}: the broadcaster token for {@code /oauth/broadcaster}; otherwise the setup token, the main panel login or its passkey
 * session</li>
 * <li>everything else, including the websockets, which check their sign-in themselves: allowed</li>
 * </ol>
 * The logins are read from the handlers on every request, so a changed login applies at once. Missing and wrong credentials get the same
 * answer. The checks run on {@link Schedulers#boundedElastic()}, since they may read the database
 * <p>
 * No sign-in is kept between requests, and Spring Security's own login pages, CSRF tokens and headers are turned off; the handlers set their
 * own headers
 * <p>
 * The application context creates its beans lazily, so this configuration is set up when the web server asks for the
 * {@link org.springframework.security.web.server.WebFilterChainProxy} as it starts
 *
 * @author mcawful
 */
@Configuration(proxyBeanMethods = false)
@EnableWebFluxSecurity
public class WebSecurityConfiguration {

    /**
     * The paths served by {@link HTTPPanelAndYTHandler}
     */
    private static final Set<String> PANEL_PATHS = Set.of("/panel", "/ytplayer");
    /**
     * The paths served by {@link HTTPAuthenticatedHandler}
     */
    private static final Set<String> API_PATHS = Set.of("/authcheck", "/dbquery", "/games", "/get-lang", "/inistore", "/lang", "/logs");
    /**
     * The paths served by {@link HttpSetupHandler}
     */
    private static final Set<String> SETUP_PATHS = Set.of("/setup");
    /**
     * The paths served by {@link HTTPOAuthHandler}
     */
    private static final Set<String> OAUTH_PATHS = Set.of("/oauth");
    /**
     * The login page used when no handler is available to name it
     */
    private static final String DEFAULT_LOGIN_URI = "/panel/login/";

    private final ObjectProvider<PhantomBot> phantomBotProvider;
    private final CaselessProperties caselessProperties;

    /**
     * Constructor
     *
     * @param phantomBotProvider Provides the bot, which holds the HTTP handlers
     * @param caselessProperties The bot properties
     */
    public WebSecurityConfiguration(ObjectProvider<PhantomBot> phantomBotProvider, CaselessProperties caselessProperties) {
        this.phantomBotProvider = phantomBotProvider;
        this.caselessProperties = caselessProperties;
    }

    /**
     * The chain for the panel and the YouTube player
     *
     * @param http The builder
     * @return The chain
     */
    @Bean
    @Order(1)
    SecurityWebFilterChain panelSecurityWebFilterChain(ServerHttpSecurity http) {
        return gatedChain(http, PANEL_PATHS, this::checkPanel, exchange -> redirectToLogin(exchange, DEFAULT_LOGIN_URI));
    }

    /**
     * The chain for the API paths
     *
     * @param http The builder
     * @return The chain
     */
    @Bean
    @Order(2)
    SecurityWebFilterChain apiSecurityWebFilterChain(ServerHttpSecurity http) {
        return gatedChain(http, API_PATHS, this::checkApi, WebSecurityConfiguration::unauthorized);
    }

    /**
     * The chain for the Bot Setup page
     *
     * @param http The builder
     * @return The chain
     */
    @Bean
    @Order(3)
    SecurityWebFilterChain setupSecurityWebFilterChain(ServerHttpSecurity http) {
        return gatedChain(http, SETUP_PATHS, this::checkSetup, exchange -> redirectToLogin(exchange, DEFAULT_LOGIN_URI));
    }

    /**
     * The chain for the OAuth pages
     *
     * @param http The builder
     * @return The chain
     */
    @Bean
    @Order(4)
    SecurityWebFilterChain oauthSecurityWebFilterChain(ServerHttpSecurity http) {
        return gatedChain(http, OAUTH_PATHS, this::checkOAuth, exchange -> redirectToLogin(exchange, DEFAULT_LOGIN_URI));
    }

    /**
     * The chain for every other request, which is allowed
     *
     * @param http The builder
     * @return The chain
     */
    @Bean
    @Order(Ordered.LOWEST_PRECEDENCE)
    SecurityWebFilterChain openSecurityWebFilterChain(ServerHttpSecurity http) {
        return commonSettings(http).authorizeExchange(authorize -> authorize.anyExchange().permitAll()).build();
    }

    /**
     * Checks a request to {@code /panel} or {@code /ytplayer}
     *
     * @param exchange The exchange
     * @return {@code null} if allowed; otherwise the response to send
     */
    private Supplier<Mono<Void>> checkPanel(ServerWebExchange exchange) {
        HTTPPanelAndYTHandler handler = this.phantomBot() == null ? null : this.phantomBot().getHTTPPanelAndYTHandler();
        HttpBasicAuthenticationHandler authHandler = handler == null ? null : handler.getAuthHandler();

        if (authHandler != null && authHandler.isAuthorized(exchange.getRequest().getHeaders(), HttpServerPageHandler.rawUri(exchange),
                exchange.getAttributes())) {
            return null;
        }

        String loginUri = authHandler == null ? DEFAULT_LOGIN_URI : authHandler.getLoginUri();
        return () -> redirectToLogin(exchange, loginUri);
    }

    /**
     * Checks a request to one of the API paths
     *
     * @param exchange The exchange
     * @return {@code null} if allowed; otherwise the response to send
     */
    private Supplier<Mono<Void>> checkApi(ServerWebExchange exchange) {
        HTTPAuthenticatedHandler handler = this.phantomBot() == null ? null : this.phantomBot().getHTTPAuthenticatedHandler();
        HttpSharedTokenOrPasswordAuthenticationHandler authHandler = handler == null ? null : handler.getAuthHandler();

        if (authHandler != null && authHandler.isAuthorized(exchange.getRequest().getHeaders(), HttpServerPageHandler.queryParameters(exchange))) {
            return null;
        }

        return () -> unauthorized(exchange);
    }

    /**
     * Checks a request to the Bot Setup page
     * <p>
     * A refused request replaces the setup token and prints the new one in the console. The redirect uses the login page of the token it
     * replaced
     *
     * @botproperty allowpanelusertosetup - If `true`, the panel login can access the setup page; else only the random token. Default `true`
     * @botpropertycatsort allowpanelusertosetup 20 10 Admin
     *
     * @param exchange The exchange
     * @return {@code null} if allowed; otherwise the response to send
     */
    private Supplier<Mono<Void>> checkSetup(ServerWebExchange exchange) {
        HttpSetupHandler handler = this.phantomBot() == null ? null : this.phantomBot().getHTTPSetupHandler();

        if (handler == null) {
            return () -> redirectToLogin(exchange, DEFAULT_LOGIN_URI);
        }

        String rawUri = HttpServerPageHandler.rawUri(exchange);
        HttpBasicAuthenticationHandler authHandler = handler.getAuthHandler();
        HttpBasicAuthenticationHandler tokenAuthHandler = handler.getTokenAuthHandler();
        boolean isPanelLogin = authHandler.isAuthorized(exchange.getRequest().getHeaders(), rawUri, exchange.getAttributes())
                || this.isMainLoginSession(exchange);

        if ((this.caselessProperties.getPropertyAsBoolean("allowpanelusertosetup", true) && isPanelLogin)
                || tokenAuthHandler.isAuthorized(exchange.getRequest().getHeaders(), rawUri, exchange.getAttributes())) {
            return null;
        }

        return () -> {
            String token = handler.changeToken(isPanelLogin);

            com.gmt2001.Console.out.println();
            com.gmt2001.Console.out.println("User for Setup Login: Token");
            com.gmt2001.Console.out.println("Password for Setup Login: " + token);
            com.gmt2001.Console.out.println();

            return redirectToLogin(exchange, tokenAuthHandler.getLoginUri());
        };
    }

    /**
     * Checks a request to the OAuth pages
     *
     * @param exchange The exchange
     * @return {@code null} if allowed; otherwise the response to send
     */
    private Supplier<Mono<Void>> checkOAuth(ServerWebExchange exchange) {
        HTTPOAuthHandler handler = this.phantomBot() == null ? null : this.phantomBot().getHTTPOAuthHandler();

        if (handler == null) {
            return () -> redirectToLogin(exchange, DEFAULT_LOGIN_URI);
        }

        String rawUri = HttpServerPageHandler.rawUri(exchange);

        if (rawUri.startsWith("/oauth/broadcaster")) {
            HttpBasicAuthenticationHandler broadcasterAuthHandler = handler.getBroadcasterAuthHandler();

            if (broadcasterAuthHandler.isAuthorized(exchange.getRequest().getHeaders(), rawUri, exchange.getAttributes())) {
                return null;
            }

            return () -> redirectToLogin(exchange, broadcasterAuthHandler.getLoginUri());
        }

        HttpSetupHandler setupHandler = this.phantomBot().getHTTPSetupHandler();
        HttpBasicAuthenticationHandler authHandler = handler.getAuthHandler();

        if ((setupHandler != null && setupHandler.getTokenAuthHandler().isAuthorized(exchange.getRequest().getHeaders(), rawUri, exchange.getAttributes()))
                || this.isMainLoginSession(exchange)
                || authHandler.isAuthorized(exchange.getRequest().getHeaders(), rawUri, exchange.getAttributes())) {
            return null;
        }

        return () -> redirectToLogin(exchange, authHandler.getLoginUri());
    }

    /**
     * Checks if a request carries a passkey session of the main login, and if so puts its {@link PanelUser} into the exchange attributes
     *
     * @param exchange The exchange
     * @return {@code true} if it does
     */
    private boolean isMainLoginSession(ServerWebExchange exchange) {
        PanelUser user = PanelPasskeyHandler.getMainLoginSessionUser(exchange.getRequest().getHeaders());

        if (user != null) {
            exchange.getAttributes().put(HttpServerPageHandler.ATTR_AUTH_USER, user);
            return true;
        }

        return false;
    }

    /**
     * Gets the bot
     *
     * @return The bot; {@code null} if it is not available
     */
    private PhantomBot phantomBot() {
        return this.phantomBotProvider.getIfAvailable();
    }

    /**
     * Redirects to a login page with {@code 303 See Other}, adding the request URI as the {@code kickback} parameter
     *
     * @param exchange The exchange
     * @param loginUri The login page
     * @return Completes when the response has been sent
     */
    private static Mono<Void> redirectToLogin(ServerWebExchange exchange, String loginUri) {
        com.gmt2001.Console.debug.println("303 " + exchange.getRequest().getMethod().name() + ": " + HttpServerPageHandler.decodedPath(exchange));
        return HttpServerPageHandler.sendRedirect(exchange, HttpResponseStatus.SEE_OTHER, loginUri + (loginUri.contains("?") ? "&" : "?") + "kickback="
                + URLEncoder.encode(HttpServerPageHandler.rawUri(exchange), StandardCharsets.UTF_8), null);
    }

    /**
     * Sends {@code 401 Unauthorized}, without a {@code WWW-Authenticate} header
     *
     * @param exchange The exchange
     * @return Completes when the response has been sent
     */
    private static Mono<Void> unauthorized(ServerWebExchange exchange) {
        com.gmt2001.Console.debug.println("401 " + exchange.getRequest().getMethod().name() + ": " + HttpServerPageHandler.decodedPath(exchange));
        return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.UNAUTHORIZED);
    }

    /**
     * Sends {@code 500 Internal Server Error} after a check failed with an exception, and logs it
     *
     * @param exchange The exchange
     * @param ex The exception
     * @return Completes when the response has been sent
     */
    private static Mono<Void> serverError(ServerWebExchange exchange, Exception ex) {
        com.gmt2001.Console.err.println("500 " + exchange.getRequest().getMethod().name() + ": " + HttpServerPageHandler.decodedPath(exchange) + " >> "
                + ex.toString());
        com.gmt2001.Console.err.printStackTrace(ex);
        return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.INTERNAL_SERVER_ERROR);
    }

    /**
     * Turns off what every chain does without: stored sign-ins, saved requests, CSRF tokens, Spring Security's headers and login pages
     *
     * @param http The builder
     * @return The builder
     */
    private static ServerHttpSecurity commonSettings(ServerHttpSecurity http) {
        return http.securityContextRepository(NoOpServerSecurityContextRepository.getInstance())
                .requestCache(requestCache -> requestCache.requestCache(NoOpServerRequestCache.getInstance()))
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .headers(ServerHttpSecurity.HeaderSpec::disable)
                .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
                .logout(ServerHttpSecurity.LogoutSpec::disable)
                .anonymous(ServerHttpSecurity.AnonymousSpec::disable);
    }

    /**
     * Builds a chain that runs a check on the requests to some paths
     *
     * @param http The builder
     * @param paths The registered paths of the handlers this chain covers
     * @param gate The check
     * @param entryPoint The response to a request that reaches the authorization step without a sign-in, which the check does not allow
     * @return The chain
     */
    private static SecurityWebFilterChain gatedChain(ServerHttpSecurity http, Set<String> paths, Gate gate,
            Function<ServerWebExchange, Mono<Void>> entryPoint) {
        AuthenticationWebFilter filter = new AuthenticationWebFilter(authenticationManager(gate));
        filter.setServerAuthenticationConverter(exchange -> Mono.just(new GateAuthentication(exchange)));
        filter.setSecurityContextRepository(NoOpServerSecurityContextRepository.getInstance());
        filter.setAuthenticationFailureHandler((webFilterExchange, ex) -> ex instanceof RefusedException refused
                ? refused.getResponse().get()
                : entryPoint.apply(webFilterExchange.getExchange()));

        return commonSettings(http.securityMatcher(handlerMatcher(paths)))
                .addFilterAt(filter, SecurityWebFiltersOrder.AUTHENTICATION)
                .exceptionHandling(exceptionHandling -> exceptionHandling
                .authenticationEntryPoint((exchange, ex) -> entryPoint.apply(exchange))
                .accessDeniedHandler((exchange, ex) -> entryPoint.apply(exchange)))
                .authorizeExchange(authorize -> authorize.anyExchange().authenticated())
                .build();
    }

    /**
     * Matches the requests whose handler is registered under one of the given paths
     * <p>
     * A path that can not be decoded fails the match with an error, so the request is not passed on
     *
     * @param paths The registered paths
     * @return The matcher
     */
    private static ServerWebExchangeMatcher handlerMatcher(Set<String> paths) {
        return exchange -> Mono.fromCallable(() -> paths.contains(HttpServerPageHandler.handlerKey(exchange)))
                .flatMap(matches -> matches ? ServerWebExchangeMatcher.MatchResult.match() : ServerWebExchangeMatcher.MatchResult.notMatch());
    }

    /**
     * Makes the authentication manager that runs a check on {@link Schedulers#boundedElastic()}
     *
     * @param gate The check
     * @return The authentication manager
     */
    private static ReactiveAuthenticationManager authenticationManager(Gate gate) {
        return authentication -> {
            ServerWebExchange exchange = ((GateAuthentication) authentication).getExchange();

            return Mono.fromCallable(() -> {
                Supplier<Mono<Void>> refusal;

                try {
                    refusal = gate.check(exchange);
                } catch (Exception ex) {
                    refusal = () -> serverError(exchange, ex);
                }

                if (refusal != null) {
                    throw new RefusedException(refusal);
                }

                Object user = exchange.getAttribute(HttpServerPageHandler.ATTR_AUTH_USER);
                return (Authentication) new GateAuthentication(user != null ? user : HttpServerPageHandler.decodedPath(exchange));
            }).subscribeOn(Schedulers.boundedElastic());
        };
    }

    /**
     * A check run before a request reaches its handler
     */
    @FunctionalInterface
    private interface Gate {

        /**
         * Checks a request
         *
         * @param exchange The exchange
         * @return {@code null} if the request is allowed; otherwise a supplier of the response to send instead
         */
        Supplier<Mono<Void>> check(ServerWebExchange exchange);
    }

    /**
     * Carries a request to the check, and after a successful check, the signed-in {@link PanelUser} or the path
     */
    private static final class GateAuthentication extends AbstractAuthenticationToken {

        private static final long serialVersionUID = 1L;
        private final transient ServerWebExchange exchange;
        private final transient Object principal;

        /**
         * Constructor for a request that has not been checked yet
         *
         * @param exchange The exchange
         */
        GateAuthentication(ServerWebExchange exchange) {
            super(List.of());
            this.exchange = exchange;
            this.principal = null;
        }

        /**
         * Constructor for a request that passed its check
         *
         * @param principal The signed-in {@link PanelUser}, or the path if there is none
         */
        GateAuthentication(Object principal) {
            super(List.of());
            this.exchange = null;
            this.principal = principal;
            this.setAuthenticated(true);
        }

        /**
         * Gets the exchange of a request that has not been checked yet
         *
         * @return The exchange
         */
        ServerWebExchange getExchange() {
            return this.exchange;
        }

        /**
         * There are no credentials kept
         *
         * @return {@code null}
         */
        @Override
        public Object getCredentials() {
            return null;
        }

        /**
         * Gets the signed-in {@link PanelUser}, or the path if there is none
         *
         * @return The principal; {@code null} before the check
         */
        @Override
        public Object getPrincipal() {
            return this.principal;
        }
    }

    /**
     * Ends the check of a refused request, carrying the response to send
     */
    private static final class RefusedException extends AuthenticationException {

        private static final long serialVersionUID = 1L;
        private final transient Supplier<Mono<Void>> response;

        /**
         * Constructor
         *
         * @param response The response to send
         */
        RefusedException(Supplier<Mono<Void>> response) {
            super("Refused");
            this.response = response;
        }

        /**
         * Gets the response to send
         *
         * @return The response
         */
        Supplier<Mono<Void>> getResponse() {
            return this.response;
        }
    }
}
