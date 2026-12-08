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

import java.util.Set;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.authentication.ReactiveAuthenticationManager;
import org.springframework.security.authentication.ReactiveAuthenticationManagerResolver;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.SecurityWebFiltersOrder;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.WebFilterExchange;
import org.springframework.security.web.server.authentication.AuthenticationWebFilter;
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository;
import org.springframework.security.web.server.savedrequest.NoOpServerRequestCache;
import org.springframework.security.web.server.util.matcher.ServerWebExchangeMatcher;
import org.springframework.web.server.ServerWebExchange;

import reactor.core.publisher.Mono;
import tv.phantombot.web.api.HTTPAuthenticatedHandler;
import tv.phantombot.web.oauth.HTTPOAuthHandler;
import tv.phantombot.web.pages.HTTPPanelAndYTHandler;
import tv.phantombot.web.panel.user.PanelUser;
import tv.phantombot.web.security.auth.PanelAuthentication;
import tv.phantombot.web.security.auth.PanelPrincipal;
import tv.phantombot.web.security.auth.SignInManagers;
import tv.phantombot.web.security.auth.SignInRefusal;
import tv.phantombot.web.security.auth.SignInRequest;
import tv.phantombot.web.server.HttpServerPageHandler;
import tv.phantombot.web.server.WebHandlerRegistry;
import tv.phantombot.web.setup.HttpSetupHandler;

/**
 * Decides which HTTP requests may reach their handler
 * <p>
 * A request goes to the handler registered for the longest prefix of its decoded path
 * ({@link HttpServerPageHandler#handlerKey(ServerWebExchange, WebHandlerRegistry)}), and the chains below pick the check with the same
 * lookup, so the check always belongs to the handler that answers. In order:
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
 * Each chain takes the request apart into a {@link SignInRequest}, checks it with one of the {@link SignInManagers}, and answers a refusal
 * with a {@link SignInRefusal}. Missing and wrong credentials get the same answer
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

    private final ObjectProvider<CredentialsService> credentialsProvider;
    private final SignInManagers managers;
    private final ObjectProvider<WebHandlerRegistry> registryProvider;

    /**
     * Constructor
     *
     * @param credentialsProvider Provides the setup token
     * @param managers The sign-in checks of the chains
     * @param registryProvider Provides the registered handlers
     */
    public WebSecurityConfiguration(ObjectProvider<CredentialsService> credentialsProvider, SignInManagers managers,
            ObjectProvider<WebHandlerRegistry> registryProvider) {
        this.credentialsProvider = credentialsProvider;
        this.managers = managers;
        this.registryProvider = registryProvider;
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
        return signInChain(http, PANEL_PATHS, single(this.managers.panel()), SignInRefusal.loginRedirect());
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
        return signInChain(http, API_PATHS, single(this.managers.api()), SignInRefusal.unauthorized());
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
        return signInChain(http, SETUP_PATHS, single(this.managers.setup()), SignInRefusal.setupToken(this.credentialsProvider));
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
        return signInChain(http, OAUTH_PATHS, this.managers.oauth(), SignInRefusal.loginRedirect());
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
     * Builds a chain that checks the sign-in of the requests to some paths
     * <p>
     * Every request is taken apart and checked, so a request with no credentials is refused by the check as one with wrong credentials
     * is; the refusal also answers in the cases where Spring Security would answer by itself
     *
     * @param http The builder
     * @param paths The registered paths of the handlers this chain covers
     * @param managers Picks the sign-in check of a request
     * @param refusal The answer to a refused request
     * @return The chain
     */
    private SecurityWebFilterChain signInChain(ServerHttpSecurity http, Set<String> paths,
            ReactiveAuthenticationManagerResolver<ServerWebExchange> managers, SignInRefusal refusal) {
        AuthenticationWebFilter filter = new AuthenticationWebFilter(managers);
        filter.setServerAuthenticationConverter(exchange -> Mono.fromCallable(() -> new PanelAuthentication(SignInRequest.of(exchange))));
        filter.setSecurityContextRepository(NoOpServerSecurityContextRepository.getInstance());
        filter.setAuthenticationSuccessHandler(WebSecurityConfiguration::onSignedIn);
        filter.setAuthenticationFailureHandler(refusal);

        return commonSettings(http.securityMatcher(handlerMatcher(paths)))
                .addFilterAt(filter, SecurityWebFiltersOrder.AUTHENTICATION)
                .exceptionHandling(exceptionHandling -> exceptionHandling.authenticationEntryPoint(refusal).accessDeniedHandler(refusal))
                .authorizeExchange(authorize -> authorize.anyExchange().authenticated())
                .build();
    }

    /**
     * Passes a request that signed in on to its handler, with the {@link PanelUser} who signed in, if there is one, in the exchange
     * attributes under {@link HttpServerPageHandler#ATTR_AUTH_USER}
     *
     * @param webFilterExchange The exchange and the rest of the chain
     * @param authentication The sign-in
     * @return Completes when the request has been handled
     */
    private static Mono<Void> onSignedIn(WebFilterExchange webFilterExchange, Authentication authentication) {
        ServerWebExchange exchange = webFilterExchange.getExchange();

        if (authentication.getPrincipal() instanceof PanelPrincipal principal && principal.user() != null) {
            exchange.getAttributes().put(HttpServerPageHandler.ATTR_AUTH_USER, principal.user());
        }

        return webFilterExchange.getChain().filter(exchange);
    }

    /**
     * Uses one manager for every request of a chain
     *
     * @param manager The manager
     * @return The resolver
     */
    private static ReactiveAuthenticationManagerResolver<ServerWebExchange> single(ReactiveAuthenticationManager manager) {
        return exchange -> Mono.just(manager);
    }

    /**
     * Matches the requests whose handler is registered under one of the given paths
     * <p>
     * A path that can not be decoded fails the match with an error, so the request is not passed on
     *
     * @param paths The registered paths
     * @return The matcher
     */
    private ServerWebExchangeMatcher handlerMatcher(Set<String> paths) {
        return exchange -> Mono.fromCallable(() -> paths.contains(HttpServerPageHandler.handlerKey(exchange, this.registryProvider.getObject())))
                .flatMap(matches -> matches ? ServerWebExchangeMatcher.MatchResult.match() : ServerWebExchangeMatcher.MatchResult.notMatch());
    }
}
