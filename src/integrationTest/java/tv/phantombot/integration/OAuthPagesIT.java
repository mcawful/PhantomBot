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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tv.phantombot.integration.PanelUsersIT.basic;

import java.io.IOException;
import java.io.Reader;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.Map;
import java.util.Properties;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;

/**
 * Checks the actions of the OAuth pages on a throwaway bot: checking and saving the Twitch application's Client ID and Secret, refusing
 * an authorization that is not complete, and replacing the broadcaster token
 * <p>
 * No request here reaches Twitch: an authorization is only sent once the Client ID and Secret are saved and every field is valid, which
 * no case does, and saving them the first time only starts the refresh timers
 *
 * @author mcawful
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class OAuthPagesIT {

    private ThrowawayBot bot;
    private String password;

    @BeforeAll
    void startBot() throws IOException, InterruptedException {
        this.bot = ThrowawayBot.start(Map.of());
        this.password = basic(ThrowawayBot.PANEL_USER, ThrowawayBot.panelPasswordDigest());
    }

    @AfterAll
    void stopBot() throws IOException, InterruptedException {
        if (this.bot != null) {
            this.bot.close();
        }
    }

    /**
     * Sends a request
     *
     * @param method the method
     * @param path the path
     * @param authorization the {@code Authorization} header
     * @param body the form body; {@code null} for none
     * @return the response
     */
    private HttpResponse<String> send(String method, String path, String authorization, String body) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(this.bot.uri(path)).timeout(Duration.ofSeconds(10)).header("Authorization", authorization)
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body)).build();
        return this.bot.client().send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    /**
     * Sends a request that must be answered with 200, and returns the text
     */
    private String text(String method, String path, String authorization, String body) throws IOException, InterruptedException {
        HttpResponse<String> response = this.send(method, path, authorization, body);
        assertEquals(200, response.statusCode(), method + " " + path);
        assertEquals("text/html; charset=UTF-8", response.headers().firstValue("Content-Type").orElse(null), method + " " + path);
        return response.body();
    }

    /**
     * Replaces the broadcaster token
     *
     * @return the new token
     */
    private String resetBroadcasterToken() throws IOException, InterruptedException {
        String token = this.text("GET", "/oauth/resetbroadcastertoken", this.password, null);
        assertEquals(40, token.length(), token);
        return token;
    }

    private static String broadcaster(String token) {
        return basic("broadcaster", ThrowawayBot.sha256(token));
    }

    /**
     * Reads the saved properties
     */
    private Properties saved() throws IOException {
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(this.bot.folder().resolve("config").resolve("botlogin.txt"), StandardCharsets.UTF_8)) {
            properties.load(reader);
        }
        return properties;
    }

    /**
     * Each new broadcaster token opens the broadcaster page, and the one before stops working
     */
    @Test
    @Order(1)
    void resetReplacesBroadcasterToken() throws IOException, InterruptedException {
        String first = this.resetBroadcasterToken();
        assertEquals(200, this.send("GET", "/oauth/broadcaster", broadcaster(first), null).statusCode());

        String second = this.resetBroadcasterToken();
        assertNotEquals(first, second);
        assertEquals(303, this.send("GET", "/oauth/broadcaster", broadcaster(first), null).statusCode());
        assertEquals(200, this.send("GET", "/oauth/broadcaster", broadcaster(second), null).statusCode());
        // The broadcaster token does not open the main OAuth page, nor replace itself
        assertEquals(303, this.send("GET", "/oauth/", broadcaster(second), null).statusCode());
        assertEquals(303, this.send("GET", "/oauth/resetbroadcastertoken", broadcaster(second), null).statusCode());
    }

    /**
     * An authorization with a field missing or wrong, or without a saved Client ID and Secret, is refused without asking Twitch
     */
    @Test
    @Order(2)
    void incompleteAuthorizationIsRefused() throws IOException, InterruptedException {
        String token = this.resetBroadcasterToken();
        String invalid = "false|invalid input";

        assertEquals(invalid, this.text("POST", "/oauth/authorize", this.password, ""));
        assertEquals(invalid, this.text("POST", "/oauth/authorize", this.password, "code=c&type=bot"));
        assertEquals(invalid, this.text("POST", "/oauth/authorize", this.password, "code=&type=bot&redirect_uri=http%3A%2F%2Fx"));
        assertEquals(invalid, this.text("POST", "/oauth/authorize", this.password, "code=c&type=other&redirect_uri=http%3A%2F%2Fx"));
        // Complete, but no Client ID and Secret are saved yet
        assertEquals(invalid, this.text("POST", "/oauth/authorize", this.password, "code=c&type=bot&redirect_uri=http%3A%2F%2Fx"));
        assertEquals(invalid, this.text("POST", "/oauth/broadcaster/authorize", broadcaster(token), "code=c&type=broadcaster&redirect_uri=http%3A%2F%2Fx"));
        // The broadcaster page only authorizes the broadcaster
        assertEquals(invalid, this.text("POST", "/oauth/broadcaster/authorize", broadcaster(token), "code=c&type=bot&redirect_uri=http%3A%2F%2Fx"));
    }

    /**
     * Without a Client ID and Secret both pages answer {@code false}; a save with a field missing or blank changes nothing
     */
    @Test
    @Order(3)
    void incompleteIdAndSecretAreRefused() throws IOException, InterruptedException {
        String token = this.resetBroadcasterToken();

        assertEquals("false", this.text("GET", "/oauth/checkidsecret", this.password, null));
        assertEquals("false", this.text("GET", "/oauth/broadcaster/checkidsecret", broadcaster(token), null));
        assertEquals("false", this.text("PUT", "/oauth/saveidsecret", this.password, "clientid=madeUpId1"));
        assertEquals("false", this.text("PUT", "/oauth/saveidsecret", this.password, "clientid=madeUpId1&clientsecret=%20"));
        assertEquals("false", this.text("PUT", "/oauth/saveidsecret", this.password, "clientid=&clientsecret=madeUpSecret"));
        assertEquals("false", this.text("GET", "/oauth/checkidsecret", this.password, null));
    }

    /**
     * Saving the Client ID and Secret answers with the ID as sent; both are stored trimmed, the Secret without what comes before a dot or
     * from {@code New} on, as a copy from the Twitch console may hold. Both pages then answer with the ID
     */
    @Test
    @Order(4)
    void idAndSecretAreSaved() throws IOException, InterruptedException {
        String token = this.resetBroadcasterToken();

        assertEquals(" madeUpId1 ", this.text("PUT", "/oauth/saveidsecret", this.password, "clientid=+madeUpId1+&clientsecret=abc.madeUpSecret1NewTail"));
        assertEquals("madeUpId1", this.text("GET", "/oauth/checkidsecret", this.password, null));
        assertEquals("madeUpId1", this.text("GET", "/oauth/broadcaster/checkidsecret", broadcaster(token), null));

        Properties saved = this.saved();
        assertEquals("madeUpId1", saved.getProperty("clientid"));
        assertEquals("madeUpSecret1", saved.getProperty("clientsecret"));
        assertTrue(this.bot.isRunning());
    }
}
