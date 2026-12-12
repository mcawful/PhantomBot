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
package tv.phantombot.web.passkeys;

import java.nio.charset.StandardCharsets;

import org.json.JSONException;
import org.json.JSONObject;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ServerWebExchange;

import tv.phantombot.config.CaselessProperties;
import tv.phantombot.web.passkeys.PanelPasskeyTable.PasskeyRecord;
import tv.phantombot.web.panel.user.ConfigLogins;
import tv.phantombot.web.panel.user.PanelAuthenticationService;
import tv.phantombot.web.panel.user.PanelUser;
import tv.phantombot.web.panel.user.PanelUserRepository;
import tv.phantombot.web.panel.user.PanelUserService;
import tv.phantombot.web.server.HttpServerPageHandler;

import io.netty.handler.codec.http.HttpResponseStatus;
import reactor.core.publisher.Mono;

/**
 * Answers the requests of the login page to {@code /panel/login/passkey/}: signing in with a passkey, which sets the
 * session cookie of {@link PanelSessionStore}, signing out, and adding a passkey with a setup link. These requests
 * are not authenticated
 *
 * @author mcawful
 */
@Component
public final class PasskeyHttpEndpoint {

    /**
     * The path the sign-in requests are served from
     */
    private static final String HTTP_PATH = "/panel/login/passkey/";
    /**
     * How long a session lasts when the user does not ask to be remembered, in milliseconds
     */
    private static final long SESSION_LIFETIME_MILLIS = 86400000L;
    /**
     * How long a session lasts at most, in milliseconds
     */
    private static final long SESSION_LIFETIME_FOREVER_MILLIS = 30L * 86400000L;

    private final CaselessProperties caselessProperties;
    private final PasskeyService passkeys;
    private final PasskeyStore store;
    private final PasskeyVerifier verifier;
    private final PanelSessionStore sessions;
    private final PanelUserRepository users;
    private final PanelAuthenticationService authentication;
    private final PanelUserService userService;
    private final ConfigLogins configLogins;

    /**
     * A response to a request from the login page
     *
     * @param status the status
     * @param json the JSON body; {@code null} for none
     * @param cookie the value of the {@code Set-Cookie} header; {@code null} for none
     */
    private record Reply(HttpResponseStatus status, String json, String cookie) {

        /**
         * A response with a JSON body and no cookie
         *
         * @param status the status
         * @param json the JSON body
         */
        Reply(HttpResponseStatus status, String json) {
            this(status, json, null);
        }

        /**
         * A response with no body and no cookie
         *
         * @param status the status
         */
        Reply(HttpResponseStatus status) {
            this(status, null, null);
        }
    }

    /**
     * Constructor
     *
     * @param caselessProperties the bot's settings
     * @param passkeys the passkeys of panel users
     * @param store the stored passkeys and setup links
     * @param verifier checks sign-ins
     * @param sessions the passkey sessions
     * @param users the panel users
     * @param authentication records sign-ins
     * @param userService removes a temporary password when a setup link is used
     * @param configLogins the logins from botlogin.txt, which a setup link of the main login makes passwordless
     */
    public PasskeyHttpEndpoint(CaselessProperties caselessProperties, PasskeyService passkeys, PasskeyStore store, PasskeyVerifier verifier,
            PanelSessionStore sessions, PanelUserRepository users, PanelAuthenticationService authentication, PanelUserService userService,
            ConfigLogins configLogins) {
        this.caselessProperties = caselessProperties;
        this.passkeys = passkeys;
        this.store = store;
        this.verifier = verifier;
        this.sessions = sessions;
        this.users = users;
        this.authentication = authentication;
        this.userService = userService;
        this.configLogins = configLogins;
    }

    /**
     * Handles a request to {@code /panel/login/passkey/}
     *
     * @param exchange the {@link ServerWebExchange} of the request
     * @param body the request body
     * @return the {@link Mono} that sends the response
     */
    public Mono<Void> handle(ServerWebExchange exchange, byte[] body) {
        String path = HttpServerPageHandler.decodedPath(exchange);
        HttpMethod method = exchange.getRequest().getMethod();
        HttpHeaders headers = exchange.getRequest().getHeaders();
        Reply res;

        if (path.equals(HTTP_PATH + "session") && method.equals(HttpMethod.GET)) {
            PanelSession session = this.sessions.find(headers);
            PanelUser user = session == null ? null : session.getUser();
            JSONObject result = new JSONObject().put("authenticated", user != null);

            if (user != null) {
                result.put("username", user.getUsername());
            }

            res = new Reply(HttpResponseStatus.OK, result.toString());
        } else if (!method.equals(HttpMethod.POST)) {
            res = new Reply(HttpResponseStatus.METHOD_NOT_ALLOWED);
        } else if (path.equals(HTTP_PATH + "options")) {
            res = new Reply(HttpResponseStatus.OK, new JSONObject()
                    .put("challenge", this.verifier.createChallenge())
                    .put("timeout", PasskeyVerifier.CHALLENGE_TTL_MILLIS)
                    .put("userVerification", "required").toString());
        } else if (path.equals(HTTP_PATH + "verify")) {
            res = this.login(headers, body);
        } else if (path.equals(HTTP_PATH + "setup/options")) {
            res = this.setupOptions(headers, body);
        } else if (path.equals(HTTP_PATH + "setup/verify")) {
            res = this.setup(headers, body);
        } else if (path.equals(HTTP_PATH + "logout")) {
            res = new Reply(HttpResponseStatus.NO_CONTENT, null,
                    this.sessions.end(headers) ? PanelSessionStore.COOKIE + "=; Path=/; HttpOnly; SameSite=Lax; Max-Age=0" : null);
        } else {
            res = new Reply(HttpResponseStatus.NOT_FOUND);
        }

        tv.phantombot.console.debug.println(res.status().code() + " " + method.name() + ": " + path);

        HttpHeaders extraHeaders = null;

        if (res.cookie() != null) {
            extraHeaders = new HttpHeaders();
            extraHeaders.add(HttpHeaders.SET_COOKIE, res.cookie());
        }

        return HttpServerPageHandler.sendHttpResponse(exchange, res.status(), res.json() == null ? null : res.json().getBytes(StandardCharsets.UTF_8),
                res.json() == null ? null : "json", extraHeaders);
    }

    /**
     * Verifies the response to {@code navigator.credentials.get()} and starts a session
     *
     * @param headers the request headers
     * @param body the request body, a JSON object of {@code id}, {@code clientDataJSON},
     *            {@code authenticatorData}, {@code signature} (all base64url encoded) and {@code remember}
     * @return the response; every failure gets the same {@code 401} so nothing is revealed about why
     */
    private Reply login(HttpHeaders headers, byte[] body) {
        try {
            JSONObject request = readJson(headers, body);
            byte[] credentialId = PasskeyVerifier.decode(request.optString("id"), PasskeyVerifier.MAX_CREDENTIAL_ID);
            PasskeyRecord passkey = this.store.find(PasskeyService.hashCredentialId(credentialId));

            if (passkey == null || !passkey.credentialId().equals(PasskeyVerifier.encode(credentialId))) {
                throw new IllegalArgumentException("Unknown passkey");
            }

            PanelUser user = this.users.findByName(passkey.username());

            if (user == null || !user.isEnabled() || !this.passkeys.canUse(user)) {
                throw new IllegalArgumentException("User does not exist, is disabled, or can not use passkeys");
            }

            if (!passkey.origin().equals(headers.getFirst(HttpHeaders.ORIGIN))) {
                throw new IllegalArgumentException("Request did not come from the origin of the passkey");
            }

            long signCount = this.verifier.verifyAssertion(
                    PasskeyVerifier.decode(request.optString("clientDataJSON"), PasskeyVerifier.MAX_CLIENT_DATA),
                    PasskeyVerifier.decode(request.optString("authenticatorData"), PasskeyVerifier.MAX_AUTH_DATA),
                    PasskeyVerifier.decode(request.optString("signature"), PasskeyVerifier.MAX_KEY),
                    PasskeyVerifier.decode(passkey.publicKey(), PasskeyVerifier.MAX_KEY), passkey.origin(), passkey.signCount());

            // The counter is saved only if nothing changed the passkey since it was read: a second sign-in with the same
            // counter, as a cloned authenticator would make, or a removal or move of the passkey with its user, which
            // then waits for the session and ends it
            return this.store.locked(() -> {
                if (!this.store.updateSignCount(passkey, signCount)) {
                    throw new IllegalArgumentException("The passkey changed during the sign-in");
                }

                this.authentication.recordLogin(user);
                return this.startSession(user, passkey.origin(), passkey.idHash(), request.optString("remember"));
            });
        } catch (IllegalArgumentException | JSONException ex) {
            tv.phantombot.console.debug.println("Passkey sign-in failed: " + ex.getMessage());
            return new Reply(HttpResponseStatus.UNAUTHORIZED, new JSONObject().put("error", "Passkey sign-in failed").toString());
        }
    }

    /**
     * Reads the JSON body of a request from the login page
     *
     * @param headers the request headers
     * @param body the request body
     * @return the body
     * @throws IllegalArgumentException if the request is not JSON
     */
    private static JSONObject readJson(HttpHeaders headers, byte[] body) {
        String contentType = headers.getFirst(HttpHeaders.CONTENT_TYPE);

        // Browsers can not send JSON across sites without the bot's permission
        if (contentType == null || !contentType.startsWith("application/json")) {
            throw new IllegalArgumentException("Wrong content type");
        }

        return new JSONObject(new String(body, StandardCharsets.UTF_8));
    }

    /**
     * Starts a session after a passkey has proven who the user is
     *
     * @param user the {@link PanelUser}
     * @param origin the origin of the passkey
     * @param idHash the {@code id} of the passkey
     * @param remember how long the user asked to stay signed in, as chosen on the login page
     * @return the response, which sets the session cookie
     */
    private Reply startSession(PanelUser user, String origin, String idHash, String remember) {
        long lifetime = SESSION_LIFETIME_MILLIS;
        String cookie = PanelSessionStore.COOKIE + "=";

        if (remember.equals("forever")) {
            lifetime = SESSION_LIFETIME_FOREVER_MILLIS;
        } else if (remember.matches("[0-9]{1,3}")) {
            lifetime = Math.min(Integer.parseInt(remember) * 3600000L, SESSION_LIFETIME_FOREVER_MILLIS);
        }

        cookie += this.sessions.create(user.getUsername(), origin, idHash, lifetime)
                + "; Path=/; HttpOnly; SameSite=Lax";

        if (origin.startsWith("https:")) {
            cookie += "; Secure";
        }

        // "Until I close the tab/browser" becomes a cookie that the browser drops by itself
        if (!remember.equals("tab") && !remember.equals("session")) {
            cookie += "; Max-Age=" + (lifetime / 1000L);
        }

        return new Reply(HttpResponseStatus.OK, new JSONObject().put("username", user.getUsername()).toString(), cookie);
    }

    /**
     * Answers a setup link request that failed
     *
     * @param ex the reason
     * @return {@code 400} with an {@code error}
     */
    private static Reply setupError(Exception ex) {
        tv.phantombot.console.debug.println("Passkey setup failed: " + ex.getMessage());
        return new Reply(HttpResponseStatus.BAD_REQUEST, new JSONObject().put("error", ex instanceof JSONException ? "Bad request" : ex.getMessage()).toString());
    }

    /**
     * Starts adding a passkey from a setup link
     *
     * @param headers the request headers
     * @param body the request body, a JSON object of {@code token}
     * @return the options for {@code navigator.credentials.create()}, or {@code 400} with an {@code error}
     */
    private Reply setupOptions(HttpHeaders headers, byte[] body) {
        try {
            String origin = headers.getFirst(HttpHeaders.ORIGIN);
            PanelUser user = this.passkeys.setupLinkUser(readJson(headers, body).optString("token"), origin);

            return new Reply(HttpResponseStatus.OK, this.passkeys.registrationOptions(origin, user, this.verifier.createChallenge()).toString());
        } catch (IllegalArgumentException | JSONException ex) {
            return setupError(ex);
        }
    }

    /**
     * Adds the passkey of a setup link, uses up the link and starts a session. A user who never
     * replaced their temporary password loses it, since they were given the link instead, and
     * the main login from botlogin.txt turns panelpasswordless on
     *
     * @param headers the request headers
     * @param body the request body, a JSON object of {@code token}, the response to
     *            {@code navigator.credentials.create()}, an optional {@code name} and {@code remember}
     * @return the response, which sets the session cookie, or {@code 400} with an {@code error}
     */
    private Reply setup(HttpHeaders headers, byte[] body) {
        try {
            JSONObject request = readJson(headers, body);
            String origin = headers.getFirst(HttpHeaders.ORIGIN);

            // Everything up to the session happens under the lock, on the user as loaded under it, so a password
            // reset, rename or delete of the user waits for the session and then ends it
            return this.store.locked(() -> {
                PanelUser user = this.passkeys.setupLinkUser(request.optString("token"), origin);
                // Any challenge the bot handed out recently will do, because the link works only once
                String challenge = new JSONObject(new String(PasskeyVerifier.decode(request.optString("clientDataJSON"), PasskeyVerifier.MAX_CLIENT_DATA),
                        StandardCharsets.UTF_8)).optString("challenge");
                String idHash = this.passkeys.register(user, request, challenge, origin);
                // A user has one link at a time, so this uses it up
                this.store.deleteLinks(user.getUsername());

                // The main login signs in with passkeys only from then on, as a user given a link for their temporary password.
                // It is switched once the passkey is saved, since botlogin.txt is not part of the database transaction
                if (user.isConfigUser() && !ConfigLogins.isPasswordless(this.caselessProperties)) {
                    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            PasskeyHttpEndpoint.this.configLogins.switchToPasswordless();
                        }
                    });
                } else if (!user.hasSetPassword()) {
                    this.userService.removePassword(user);
                }

                this.authentication.recordLogin(user);
                return this.startSession(user, origin, idHash, request.optString("remember"));
            });
        } catch (IllegalArgumentException | JSONException ex) {
            return setupError(ex);
        }
    }
}
