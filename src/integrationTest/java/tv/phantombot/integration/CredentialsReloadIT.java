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
package tv.phantombot.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tv.phantombot.integration.HttpCase.request;

import java.io.IOException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;

/**
 * Changes sign-in settings on the Bot Setup page of one bot, step by step, and checks that each applies at once: the old value is
 * refused and the new one signs in as the setting allows
 *
 * @author mcawful
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class CredentialsReloadIT {

    private static final String AUTH_FALSE = "{\"authresult\":\"false\",\"authtype\":\"none\"}";
    private static final String AUTH_READ = "{\"authresult\":\"true\",\"authtype\":\"read\"}";
    private static final String VERSION = "{\"versionresult\":\"v\",\"version\":\"X\",\"version-data\":{},\"java-version\":\"X\",\"os-version\":\"X\"}";
    private static final String ASK_VERSION = "{\"version\":\"v\"}";
    private static final Duration WAIT = Duration.ofMillis(1500);
    private static final String WEBAUTHRO = "madeUpRoTok456";
    private static final String WEBAUTH = "madeUpRwTok456";
    private static final String PANEL_PASSWORD = "madeUpPass456";
    private static final String YTAUTH = "madeUpYtTok456";
    private static final String YTAUTHRO = "madeUpYtRoTok456";
    private static final String OAUTH = "madeUpChat456";

    private ThrowawayBot bot;
    private String basic = basic(ThrowawayBot.PANEL_PASSWORD);
    private String webauth = ThrowawayBot.WEBAUTH;

    /**
     * Starts the bot
     *
     * @throws IOException if the bot does not start
     * @throws InterruptedException if interrupted
     */
    @BeforeAll
    void startBot() throws IOException, InterruptedException {
        this.bot = ThrowawayBot.start(Map.of());
    }

    /**
     * Stops the bot
     *
     * @throws IOException if the bot does not stop
     * @throws InterruptedException if interrupted
     */
    @AfterAll
    void stopBot() throws IOException, InterruptedException {
        if (this.bot != null) {
            this.bot.close();
        }
    }

    /**
     * Builds a Basic login of the panel user
     *
     * @param password the panel password
     * @return the header value
     */
    private static String basic(String password) {
        return "Basic " + Base64.getEncoder().encodeToString((ThrowawayBot.PANEL_USER + ":" + ThrowawayBot.sha256(password))
                .getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Builds the frame that signs in on a panel socket with a token
     *
     * @param token the token
     * @return the frame
     */
    private static String authenticate(String token) {
        return "{\"authenticate\":\"" + token + "\"}";
    }

    /**
     * Signs in on the panel socket with a token and asks for the version
     *
     * @param token the token
     * @return the frames received
     * @throws InterruptedException if interrupted
     */
    private List<String> panel(String token) throws InterruptedException {
        return WsConversation.converse(this.bot, "/ws/panel", WAIT, authenticate(token), ASK_VERSION);
    }

    /**
     * Saves settings on the Bot Setup page, signed in with the panel password
     *
     * @param settings the settings
     * @throws IOException if the request fails
     * @throws InterruptedException if interrupted
     */
    private void save(Map<String, String> settings) throws IOException, InterruptedException {
        HttpRequest saving = HttpRequest.newBuilder(this.bot.uri("/setup/currentProperties.json")).timeout(Duration.ofSeconds(10))
                .header("Authorization", this.basic).header("Content-Type", "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString(new JSONObject(settings).toString(), StandardCharsets.UTF_8)).build();
        HttpResponse<String> response = this.bot.client().send(saving, HttpResponse.BodyHandlers.ofString());
        assertEquals(204, response.statusCode(), "Saving " + settings.keySet() + ": " + response.body());
    }

    /**
     * The remote login hands out a read-only token changed on Bot Setup
     *
     * @throws IOException if a request fails
     * @throws InterruptedException if interrupted
     */
    @Test
    @Order(1)
    void remoteLoginHandsOutTheNewReadOnlyToken() throws IOException, InterruptedException {
        this.save(Map.of("webauthro", WEBAUTHRO));
        List<String> got = WsConversation.converse(this.bot, "/ws/panel/login", WAIT, "{\"remote\":true,\"query\":\"login\",\"params\":{\"type\":\"AuthRO\"}}");
        assertEquals(List.of(AUTH_READ, "{\"authtoken\":\"" + WEBAUTHRO + "\",\"authtype\":\"read\",\"version-data\":{}}", "[close 1000]"), got);
    }

    /**
     * A read-only token changed on Bot Setup signs in as read-only
     *
     * @throws InterruptedException if interrupted
     */
    @Test
    @Order(2)
    void newReadOnlyTokenSignsInAsReadOnly() throws InterruptedException {
        assertEquals(List.of(AUTH_READ), this.panel(WEBAUTHRO));
    }

    /**
     * The read-only token from before the change is refused
     *
     * @throws InterruptedException if interrupted
     */
    @Test
    @Order(3)
    void oldReadOnlyTokenIsRefused() throws InterruptedException {
        assertEquals(List.of(AUTH_FALSE, AUTH_FALSE), this.panel(ThrowawayBot.WEBAUTHRO));
    }

    /**
     * A read/write token changed on Bot Setup replaces the old one
     *
     * @throws IOException if a request fails
     * @throws InterruptedException if interrupted
     */
    @Test
    @Order(4)
    void newReadWriteToken() throws IOException, InterruptedException {
        this.save(Map.of("webauth", WEBAUTH));
        this.webauth = WEBAUTH;
        request("authcheck, old token", "/authcheck").header("webauth", ThrowawayBot.WEBAUTH).status(401).check(this.bot, v -> v);
        request("authcheck, new token", "/authcheck").header("webauth", WEBAUTH).status(200).check(this.bot, v -> v);
        assertEquals(List.of(AUTH_FALSE, AUTH_FALSE), this.panel(ThrowawayBot.WEBAUTH), "old token");
        assertEquals(List.of(AUTH_READ, VERSION), this.panel(WEBAUTH), "new token");
    }

    /**
     * A panel password changed on Bot Setup replaces the old one
     *
     * @throws IOException if a request fails
     * @throws InterruptedException if interrupted
     */
    @Test
    @Order(5)
    void newPanelPassword() throws IOException, InterruptedException {
        this.save(Map.of("panelpassword", PANEL_PASSWORD));
        String old = this.basic;
        this.basic = basic(PANEL_PASSWORD);
        for (String path : List.of("/panel/", "/setup/", "/oauth/")) {
            request(path + " old password", path).header("Authorization", old).status(303).check(this.bot, v -> v);
            request(path + " new password", path).header("Authorization", this.basic).status(200).check(this.bot, v -> v);
        }
    }

    /**
     * Player tokens changed on Bot Setup do not sign in on the panel socket
     *
     * @throws IOException if a request fails
     * @throws InterruptedException if interrupted
     */
    @Test
    @Order(6)
    void newPlayerTokensAreRefused() throws IOException, InterruptedException {
        this.save(Map.of("ytauth", YTAUTH, "ytauthro", YTAUTHRO));
        for (String token : List.of(YTAUTH, YTAUTHRO, ThrowawayBot.YTAUTH, ThrowawayBot.YTAUTHRO)) {
            assertEquals(List.of(AUTH_FALSE, AUTH_FALSE), this.panel(token), token);
        }
    }

    /**
     * The API password follows a chat login changed on Bot Setup
     *
     * @throws IOException if a request fails
     * @throws InterruptedException if interrupted
     */
    @Test
    @Order(7)
    void newApiPassword() throws IOException, InterruptedException {
        this.save(Map.of("oauth", "oauth:" + OAUTH));
        request("authcheck, password", "/authcheck").header("password", OAUTH).status(200).check(this.bot, v -> v);
        request("authcheck, password with oauth:", "/authcheck").header("password", "oauth:" + OAUTH).status(200).check(this.bot, v -> v);
        this.save(Map.of("oauth", "oauth:other456"));
        request("authcheck, old password", "/authcheck").header("password", OAUTH).status(401).check(this.bot, v -> v);
    }

    /**
     * Turning on passwordless sign-in on Bot Setup refuses the panel password and prints a setup link
     *
     * @throws IOException if a request fails
     * @throws InterruptedException if interrupted
     */
    @Test
    @Order(8)
    void passwordless() throws IOException, InterruptedException {
        this.save(Map.of("panelpasswordless", "true"));
        for (String path : List.of("/panel/", "/setup/", "/oauth/")) {
            request(path + " password", path).header("Authorization", this.basic).status(303).check(this.bot, v -> v);
        }
        request("authcheck, token", "/authcheck").header("webauth", this.webauth).status(200).check(this.bot, v -> v);
        String console = this.bot.console();
        assertTrue(console.contains("signs in with passkeys only (panelpasswordless) and has no passkey yet"), this.bot.consoleTail());
        assertTrue(console.contains("#setup="), this.bot.consoleTail());
    }
}
