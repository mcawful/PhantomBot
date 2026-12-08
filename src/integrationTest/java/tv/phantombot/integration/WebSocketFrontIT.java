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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Checks the websocket front: which handler a path reaches, sign-in with the {@code panellogin} cookie, binary and oversized frames,
 * the remote login's refusals, which connections receive a panel broadcast, and that open connections are closed when the bot stops
 *
 * @author mcawful
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class WebSocketFrontIT {

    private static final String AUTH_FALSE = "{\"authresult\":\"false\",\"authtype\":\"none\"}";
    private static final String AUTH_READ = "{\"authresult\":\"true\",\"authtype\":\"read\"}";
    private static final String VERSION = "{\"versionresult\":\"v\",\"version\":\"X\",\"version-data\":{},\"java-version\":\"X\",\"os-version\":\"X\"}";
    private static final String ASK_VERSION = "{\"version\":\"v\"}";
    private static final String RESTART_RESULT = "restart-bot-result";
    private static final Duration WAIT = Duration.ofMillis(1500);

    private ThrowawayBot bot;

    @BeforeAll
    void startBot() throws IOException, InterruptedException {
        this.bot = ThrowawayBot.start(Map.of());
    }

    @AfterAll
    void stopBot() throws IOException, InterruptedException {
        if (this.bot != null) {
            this.bot.close();
        }
    }

    private static String authenticate(String token) {
        return "{\"authenticate\":\"" + token + "\"}";
    }

    private static String cookie(String digest) {
        return "panellogin=" + Base64.getEncoder().encodeToString((ThrowawayBot.PANEL_USER + ":" + digest).getBytes(StandardCharsets.UTF_8));
    }

    private static Stream<Arguments> conversations() {
        String big = "{\"authenticate\":\"" + "x".repeat(70 * 1024) + "\"}";
        String login = "{\"remote\":true,\"query\":\"login\",\"params\":{\"type\":\"AuthRO\"}}";
        Map<String, String> none = Map.of();
        return Stream.of(
                Arguments.of("no handler, with a query", "/ws/nothing?x=1", none, List.of(), List.of("{\"errors\":[{\"status\":\"404\",\"title\":\"URI Path Not Found\","
                        + "\"detail\":\"The URI path '/ws/nothing?x=1' does not have a valid handler\"}]}", "[close 1008]")),
                Arguments.of("longer path on the panel", "/ws/panelX", none, List.of(authenticate(ThrowawayBot.WEBAUTH), ASK_VERSION), List.of(AUTH_READ, VERSION)),
                Arguments.of("panel with a query", "/ws/panel?x=1", none, List.of(authenticate(ThrowawayBot.WEBAUTH), ASK_VERSION), List.of(AUTH_READ, VERSION)),
                Arguments.of("binary frame", "/ws/panel", none, List.of(new byte[] { 1, 2, 3 }), List.of(AUTH_FALSE)),
                Arguments.of("frame over 64 KiB", "/ws/panel", none, List.of(big), List.of("[close 1011]")),
                Arguments.of("panellogin cookie", "/ws/panel", Map.of("Cookie", cookie(ThrowawayBot.panelPasswordDigest())), List.of(ASK_VERSION),
                        List.of(AUTH_READ, VERSION)),
                Arguments.of("wrong panellogin cookie", "/ws/panel", Map.of("Cookie", cookie(ThrowawayBot.sha256("wrong"))), List.of(ASK_VERSION),
                        List.of(AUTH_FALSE)),
                Arguments.of("remote login with a query", "/ws/panel/login?x=1", none, List.of(login),
                        List.of(AUTH_READ, "{\"authtoken\":\"" + ThrowawayBot.WEBAUTHRO + "\",\"authtype\":\"read\",\"version-data\":{}}", "[close 1000]")),
                Arguments.of("remote login, binary frame", "/ws/panel/login", none, List.of(new byte[] { 1, 2, 3 }),
                        List.of(AUTH_READ, "{\"errors\":[{\"status\":\"406\",\"title\":\"Not Acceptable\",\"detail\":\"Only Text frames are allowed\"}]}", "[close 1008]")),
                Arguments.of("remote login, other query", "/ws/panel/login", none, List.of("{\"remote\":true,\"query\":\"x\"}"),
                        List.of(AUTH_READ, "{\"errors\":[{\"status\":\"406\",\"title\":\"Not Acceptable\",\"detail\":\"Query not acceptable\"}]}", "[close 1008]"))
        );
    }

    /**
     * Sends the frames and checks everything the bot answers
     *
     * @param name the case name
     * @param path the websocket path
     * @param headers the handshake headers
     * @param frames the frames to send, text or binary
     * @param expected what must happen, in order
     * @throws InterruptedException if interrupted
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("conversations")
    void answers(String name, String path, Map<String, String> headers, List<Object> frames, List<String> expected) throws InterruptedException {
        List<String> got = WsConversation.converse(this.bot, this.bot.wsUri(path), headers, WAIT, frames.toArray());
        assertEquals(String.join("\n", expected), String.join("\n", got), name);
    }

    /**
     * A panel broadcast (the result of the restart check) reaches the read/write token and a database panel user, but not the
     * read-only token, a connection that has not signed in, or a remote login connection
     */
    @Test
    void broadcastsToSignedInPanelConnections() throws IOException, InterruptedException {
        try (PanelSocket admin = PanelSocket.open(this.bot, ThrowawayBot.WEBAUTH)) {
            String digest = ThrowawayBot.sha256(PanelUsersIT.add(admin, "broadcastviewer", true, false,
                    PanelUsersIT.permissions("dashboard", PanelUsersIT.READ)).getString("success"));

            try (PanelSocket user = PanelSocket.open(this.bot, "", Map.of("Authorization", PanelUsersIT.basic("broadcastviewer", digest)));
                    PanelSocket readOnly = PanelSocket.open(this.bot, ThrowawayBot.WEBAUTHRO);
                    PanelSocket signedOut = PanelSocket.connect(this.bot, Map.of());
                    PanelSocket remoteLogin = PanelSocket.connect(this.bot, "/ws/panel/login", Map.of())) {
                JSONObject ack = admin.send(new JSONObject().put("socket_event", "restart-bot-check").put("script", "RestartRunner")
                        .put("args", new JSONObject().put("args", new org.json.JSONArray())), Duration.ofSeconds(10));
                assertNotNull(ack, "No reply to the restart check");
                assertEquals("restart-bot-check", ack.getString("query_id"));

                JSONObject result = admin.waitFor(RESTART_RESULT, Duration.ofSeconds(10));
                assertNotNull(result, "The read/write token got no broadcast");
                assertEquals(-3, result.getJSONObject("results").getInt("code"));
                assertNotNull(user.waitFor(RESTART_RESULT, Duration.ofSeconds(5)), "The database panel user got no broadcast");
                assertNull(readOnly.waitFor(RESTART_RESULT, Duration.ofSeconds(1)), "The read-only token got the broadcast");
                assertNull(signedOut.waitFor(RESTART_RESULT, Duration.ofSeconds(1)), "A connection that has not signed in got the broadcast");
                assertNull(remoteLogin.waitFor(RESTART_RESULT, Duration.ofSeconds(1)), "A remote login connection got the broadcast");
            }
        }
    }

    /**
     * Open connections are closed with {@code 1001} when the bot stops
     */
    @Test
    void closesConnectionsWhenStopping() throws IOException, InterruptedException {
        try (ThrowawayBot stopping = ThrowawayBot.start(Map.of());
                PanelSocket panel = PanelSocket.open(stopping, ThrowawayBot.WEBAUTH)) {
            assertEquals(0, stopping.stop(), "Exit status");
            assertEquals(1001, panel.closeCode(Duration.ofSeconds(10)), "Close code");
        }
    }
}
