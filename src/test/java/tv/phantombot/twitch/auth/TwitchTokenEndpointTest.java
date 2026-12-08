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
package tv.phantombot.twitch.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * Checks the token requests against a local server standing in for Twitch: each is a form in the body of a {@code POST} to
 * {@code /token}, the answer is read as JSON, and a failure without an answer gives an error object, whatever its text holds
 *
 * @author mcawful
 */
class TwitchTokenEndpointTest {

    private HttpServer server;
    private volatile String method;
    private volatile String query;
    private volatile String contentType;
    private volatile String accept;
    private volatile Map<String, String> form;
    private volatile int status = 200;
    private volatile String answer = "{\"access_token\":\"madeUpAccess1\",\"refresh_token\":\"madeUpRefresh1\",\"expires_in\":14000}";

    @BeforeEach
    void startServer() throws IOException {
        this.server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        this.server.createContext("/oauth2/token", this::handle);
        this.server.start();
    }

    @AfterEach
    void stopServer() {
        this.server.stop(0);
    }

    private void handle(HttpExchange exchange) throws IOException {
        this.method = exchange.getRequestMethod();
        this.query = exchange.getRequestURI().getRawQuery();
        this.contentType = exchange.getRequestHeaders().getFirst("Content-Type");
        this.accept = exchange.getRequestHeaders().getFirst("Accept");
        Map<String, String> fields = new LinkedHashMap<>();
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        for (String pair : body.split("&")) {
            int eq = pair.indexOf('=');
            fields.put(URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8), URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8));
        }
        this.form = fields;

        byte[] bytes = this.answer.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(this.status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private TwitchTokenEndpoint endpoint() {
        return new TwitchTokenEndpoint("http://127.0.0.1:" + this.server.getAddress().getPort() + "/oauth2");
    }

    /**
     * Checks that the last request was a form {@code POST} with nothing in the address
     */
    private void assertForm(Map<String, String> expected) {
        assertEquals("POST", this.method);
        assertNull(this.query);
        assertEquals("application/x-www-form-urlencoded", this.contentType);
        assertEquals("application/json", this.accept);
        assertEquals(expected, this.form);
    }

    /**
     * An authorization code is sent with the Client ID, Secret and the redirect address; the answer is returned
     */
    @Test
    void authorizationCodeIsSentAsForm() {
        JSONObject result = this.endpoint().authorizationCode("madeUpId1", "madeUpSecret1", "madeUpCode&1", "http://localhost:25000/oauth/");

        assertForm(Map.of("client_id", "madeUpId1", "client_secret", "madeUpSecret1", "code", "madeUpCode&1", "grant_type", "authorization_code",
                "redirect_uri", "http://localhost:25000/oauth/"));
        assertEquals("madeUpAccess1", result.getString("access_token"));
        assertEquals("madeUpRefresh1", result.getString("refresh_token"));
        assertEquals(14000, result.getInt("expires_in"));
    }

    /**
     * A refresh token is sent with the Client ID and Secret
     */
    @Test
    void refreshTokenIsSentAsForm() {
        this.endpoint().refreshToken("madeUpId1", "madeUpSecret1", "madeUpRefresh0");

        assertForm(Map.of("client_id", "madeUpId1", "client_secret", "madeUpSecret1", "refresh_token", "madeUpRefresh0", "grant_type", "refresh_token"));
    }

    /**
     * The app token is asked for with the Client ID and Secret only
     */
    @Test
    void clientCredentialsAreSentAsForm() {
        this.endpoint().clientCredentials("madeUpId1", "madeUpSecret1");

        assertForm(Map.of("client_id", "madeUpId1", "client_secret", "madeUpSecret1", "grant_type", "client_credentials"));
    }

    /**
     * Twitch's error answer is returned as it is, so its message reaches the OAuth page
     */
    @Test
    void errorAnswerIsReturned() {
        this.status = 400;
        this.answer = "{\"status\":400,\"message\":\"Invalid authorization code\"}";

        JSONObject result = this.endpoint().authorizationCode("madeUpId1", "madeUpSecret1", "madeUpCode1", "http://localhost/");

        assertEquals(400, result.getInt("status"));
        assertEquals("Invalid authorization code", result.getString("message"));
    }

    /**
     * An answer that can not be read gives an error object, also when the reason holds a quote
     */
    @Test
    void unreadableAnswerGivesError() {
        this.answer = "{\"a\":1,\"a\":2}";

        JSONObject result = this.endpoint().clientCredentials("madeUpId1", "madeUpSecret1");

        assertEquals("Internal", result.getString("error"));
        assertEquals(0, result.getInt("status"));
        assertTrue(result.getString("message").contains("\"a\""), result.getString("message"));
    }

    /**
     * Nothing listening gives an error object
     */
    @Test
    void noServerGivesError() {
        int port = this.server.getAddress().getPort();
        this.server.stop(0);

        JSONObject result = new TwitchTokenEndpoint("http://127.0.0.1:" + port + "/oauth2").clientCredentials("madeUpId1", "madeUpSecret1");

        assertEquals("Internal", result.getString("error"));
    }

    /**
     * The text for a log or the OAuth page keeps every field but hides the tokens
     */
    @Test
    void textHidesTokens() {
        String text = TwitchTokenEndpoint.withoutTokens(new JSONObject(this.answer).put("message", "partial"));

        assertFalse(text.contains("madeUpAccess1"), text);
        assertFalse(text.contains("madeUpRefresh1"), text);
        JSONObject parsed = new JSONObject(text);
        assertEquals("[hidden]", parsed.getString("access_token"));
        assertEquals("[hidden]", parsed.getString("refresh_token"));
        assertEquals("partial", parsed.getString("message"));
        assertEquals(14000, parsed.getInt("expires_in"));
    }
}
