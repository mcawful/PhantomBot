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

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.ReactiveAuthenticationManager;
import org.springframework.security.authentication.ReactiveAuthenticationManagerResolver;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.QueryStringDecoder;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import tv.phantombot.web.WebSettings;
import tv.phantombot.web.security.CredentialsService;
import tv.phantombot.web.security.LoginToken;
import tv.phantombot.web.security.PanelSignInService;
import tv.phantombot.web.server.HttpServerPageHandler;
import tv.phantombot.web.server.PbHttpException;

/**
 * The sign-in check of each security chain, as a {@link ReactiveAuthenticationManager}
 * <p>
 * Each check runs on {@link Schedulers#boundedElastic()}, since it may read the database, except the API check, which only compares the
 * request with the credentials in memory. It never completes empty: a request that does
 * not sign in is refused with a {@link SignInRefusedException}, and a check that fails with an exception is logged and answered with
 * {@code 500 Internal Server Error}. The logins are read when the check runs, so a changed login applies at once
 *
 * @author mcawful
 */
@Component
public final class SignInManagers {

    private final ObjectProvider<CredentialsService> credentialsProvider;
    private final ObjectProvider<PanelSignInService> signInProvider;
    private final WebSettings webSettings;

    /**
     * Constructor
     *
     * @param credentialsProvider provides the setup and broadcaster tokens
     * @param signInProvider provides the sign-in checks
     * @param webSettings the web server's settings, for {@code allowpanelusertosetup}
     */
    SignInManagers(ObjectProvider<CredentialsService> credentialsProvider, ObjectProvider<PanelSignInService> signInProvider,
            WebSettings webSettings) {
        this.credentialsProvider = credentialsProvider;
        this.signInProvider = signInProvider;
        this.webSettings = webSettings;
    }

    /**
     * The check of {@code /panel} and {@code /ytplayer}: a passkey session, a panel user, or the panel login of botlogin.txt
     *
     * @return the manager
     */
    public ReactiveAuthenticationManager panel() {
        return manager(request -> this.signIn().panel(request.headers(), request.requestUri()));
    }

    /**
     * The check of the API paths: the {@code webauth} token or the bot's chat login
     *
     * @return the manager
     */
    public ReactiveAuthenticationManager api() {
        return manager(request -> this.signIn().api(request.headers(), new QueryStringDecoder(request.requestUri()).parameters()), false);
    }

    /**
     * The check of the Bot Setup page: the panel login of botlogin.txt or its passkey session, when {@code allowpanelusertosetup} allows
     * them, or the setup token printed in the console
     * <p>
     * A refusal names the login page of the setup token that was checked, and whether a panel login was refused
     *
     * @return the manager
     */
    public ReactiveAuthenticationManager setup() {
        return manager(request -> {
            PanelSignInService signIn = this.signIn();
            HttpHeaders headers = request.headers();
            LoginToken token = this.credentialsProvider.getObject().setupToken();
            PanelPrincipal panelLogin = signIn.mainLogin(headers);

            if (panelLogin == null) {
                panelLogin = signIn.mainLoginSession(headers);
            }

            if (panelLogin != null && this.webSettings.allowPanelUserToSetup()) {
                return panelLogin;
            }

            PanelPrincipal setupToken = signIn.setupToken(headers, token);

            if (setupToken != null) {
                return setupToken;
            }

            throw new SignInRefusedException(token.loginUri(), panelLogin != null);
        });
    }

    /**
     * The check of the OAuth pages: the broadcaster token for {@code /oauth/broadcaster}; otherwise the setup token, the passkey session
     * of the main login, or the panel login of botlogin.txt
     *
     * @return the resolver, which picks the check by the raw request URI
     */
    public ReactiveAuthenticationManagerResolver<ServerWebExchange> oauth() {
        ReactiveAuthenticationManager broadcaster = manager(request -> {
            LoginToken token = this.credentialsProvider.getObject().broadcasterToken();
            PanelPrincipal principal = this.signIn().broadcasterToken(request.headers(), token);

            if (principal == null) {
                throw new SignInRefusedException(token.loginUri(), false);
            }

            return principal;
        });
        ReactiveAuthenticationManager oauth = manager(request -> {
            PanelSignInService signIn = this.signIn();
            HttpHeaders headers = request.headers();
            PanelPrincipal principal = signIn.setupToken(headers, this.credentialsProvider.getObject().setupToken());

            if (principal == null) {
                principal = signIn.mainLoginSession(headers);
            }

            return principal != null ? principal : signIn.mainLogin(headers);
        });

        return exchange -> Mono.just(HttpServerPageHandler.rawUri(exchange).startsWith("/oauth/broadcaster") ? broadcaster : oauth);
    }

    /**
     * Gets the sign-in checks
     *
     * @return the service
     */
    private PanelSignInService signIn() {
        return this.signInProvider.getObject();
    }

    /**
     * Makes a manager that runs a check on {@link Schedulers#boundedElastic()}
     *
     * @param check the check
     * @return the manager
     */
    static ReactiveAuthenticationManager manager(Check check) {
        return manager(check, true);
    }

    /**
     * Makes a manager that runs a check
     *
     * @param check the check
     * @param blocking {@code true} to run the check on {@link Schedulers#boundedElastic()}, because it may read the database or wait in
     * another way; {@code false} to run it on the current thread
     * @return the manager
     */
    static ReactiveAuthenticationManager manager(Check check, boolean blocking) {
        return authentication -> {
            SignInRequest request = ((PanelAuthentication) authentication).getCredentials();

            Mono<Authentication> checked = Mono.fromCallable(() -> {
                PanelPrincipal principal;

                try {
                    principal = check.check(request);
                } catch (AuthenticationException ex) {
                    throw ex;
                } catch (RuntimeException ex) {
                    tv.phantombot.console.err.println("500 " + request.method() + ": " + request.path() + " >> " + ex.toString());
                    tv.phantombot.console.err.printStackTrace(ex);
                    throw new PbHttpException(HttpResponseStatus.INTERNAL_SERVER_ERROR);
                }

                if (principal == null) {
                    throw new SignInRefusedException(null, false);
                }

                return (Authentication) new PanelAuthentication(principal);
            });

            return blocking ? checked.subscribeOn(Schedulers.boundedElastic()) : checked;
        };
    }

    /**
     * A sign-in check
     */
    @FunctionalInterface
    interface Check {

        /**
         * Checks the sign-in of a request
         *
         * @param request the request
         * @return who signed in; {@code null} to refuse with the default login page
         * @throws SignInRefusedException to refuse with a given login page
         */
        PanelPrincipal check(SignInRequest request);
    }
}
