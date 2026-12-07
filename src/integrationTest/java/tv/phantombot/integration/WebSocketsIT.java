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

import java.io.IOException;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Checks the websocket sign-in on the panel socket with each kind of token, the remote panel login socket, and paths with no
 * handler
 *
 * @author mcawful
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class WebSocketsIT {

    private static final String AUTH_FALSE = "{\"authresult\":\"false\",\"authtype\":\"none\"}";
    private static final String AUTH_READ = "{\"authresult\":\"true\",\"authtype\":\"read\"}";
    private static final String VERSION = "{\"versionresult\":\"v\",\"version\":\"X\",\"version-data\":{},\"java-version\":\"X\",\"os-version\":\"X\"}";
    private static final String GET_ALL = "{\"panelUser\":\"q\",\"getAll\":true}";
    private static final String ASK_VERSION = "{\"version\":\"v\"}";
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

    private static String notFound(String path) {
        return "{\"errors\":[{\"status\":\"404\",\"title\":\"URI Path Not Found\",\"detail\":\"The URI path '" + path
                + "' does not have a valid handler\"}]}";
    }

    private static String authenticate(String token) {
        return "{\"authenticate\":\"" + token + "\"}";
    }

    private static String remoteLogin(String params) {
        return "{\"remote\":true,\"query\":\"login\",\"params\":" + params + "}";
    }

    private static Arguments conversation(String name, String path, List<String> frames, List<String> expected) {
        return Arguments.of(name, path, frames, expected);
    }

    private static Stream<Arguments> conversations() {
        String digest = ThrowawayBot.panelPasswordDigest();
        return Stream.of(
                conversation("no handler", "/ws/nothing", List.of(), List.of(notFound("/ws/nothing"), "[close 1008]")),
                conversation("panel, no frames", "/ws/panel", List.of(), List.of()),
                conversation("panel, wrong token", "/ws/panel", List.of(authenticate("nope"), GET_ALL), List.of(AUTH_FALSE, AUTH_FALSE)),
                // The read-only token signs in, but gets neither restricted commands nor the version
                conversation("panel, read-only token", "/ws/panel", List.of(authenticate(ThrowawayBot.WEBAUTHRO), GET_ALL, ASK_VERSION),
                        List.of(AUTH_READ)),
                conversation("panel, read/write token", "/ws/panel", List.of(authenticate(ThrowawayBot.WEBAUTH), GET_ALL, ASK_VERSION),
                        List.of(AUTH_READ, "{\"query_id\":\"q\",\"results\":[]}", VERSION)),
                conversation("panel, readauth", "/ws/panel", List.of("{\"readauth\":\"" + ThrowawayBot.WEBAUTH + "\"}", ASK_VERSION),
                        List.of(AUTH_READ, VERSION)),
                // The Song Requests player tokens only sign in on the player socket
                conversation("panel, player read-only token", "/ws/panel", List.of(authenticate(ThrowawayBot.YTAUTHRO), GET_ALL),
                        List.of(AUTH_FALSE, AUTH_FALSE)),
                conversation("panel, player token", "/ws/panel", List.of(authenticate(ThrowawayBot.YTAUTH), GET_ALL), List.of(AUTH_FALSE, AUTH_FALSE)),
                conversation("panel, not JSON", "/ws/panel", List.of("hello"), List.of(AUTH_FALSE)),
                // The tenth failed sign-in closes the connection
                conversation("panel, ten wrong tokens", "/ws/panel", Collections.nCopies(10, authenticate("nope")),
                        Stream.concat(Collections.nCopies(10, AUTH_FALSE).stream(), Stream.of("[close 1008]")).toList()),
                conversation("remote login, read-only", "/ws/panel/login", List.of(remoteLogin("{\"type\":\"AuthRO\"}")),
                        List.of(AUTH_READ, "{\"authtoken\":\"" + ThrowawayBot.WEBAUTHRO + "\",\"authtype\":\"read\",\"version-data\":{}}", "[close 1000]")),
                conversation("remote login, password", "/ws/panel/login",
                        List.of(remoteLogin("{\"type\":\"Auth\",\"user\":\"admin\",\"pass\":\"" + digest + "\"}")),
                        List.of(AUTH_READ, "{\"authtoken\":\"" + ThrowawayBot.WEBAUTH + "\",\"version-data\":{}}", "[close 1000]")),
                conversation("remote login, wrong password", "/ws/panel/login",
                        List.of(remoteLogin("{\"type\":\"Auth\",\"user\":\"admin\",\"pass\":\"nope\"}")),
                        List.of(AUTH_READ, "{\"errors\":[{\"status\":\"401\",\"title\":\"Unauthorized\",\"detail\":\"Invalid Credentials\"}]}", "[close 1008]")),
                conversation("remote login, not JSON", "/ws/panel/login", List.of("x"), List.of(AUTH_READ,
                        "{\"errors\":[{\"status\":\"500\",\"title\":\"Internal Server Error\",\"detail\":\"Unable to parse frame as JSON object\"}]}",
                        "[close 1011]")),
                // Their handlers are added once the bot has a Twitch login
                conversation("alerts without a Twitch login", "/ws/alertspolls", List.of(authenticate(ThrowawayBot.WEBAUTHRO)),
                        List.of(notFound("/ws/alertspolls"), "[close 1008]")),
                conversation("player without a Twitch login", "/ws/ytplayer", List.of(authenticate(ThrowawayBot.YTAUTHRO)),
                        List.of(notFound("/ws/ytplayer"), "[close 1008]"))
        );
    }

    /**
     * Sends the frames and checks everything the bot answers
     *
     * @param name the case name
     * @param path the websocket path
     * @param frames the frames to send
     * @param expected what must happen, in order
     * @throws InterruptedException if interrupted
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("conversations")
    void answers(String name, String path, List<String> frames, List<String> expected) throws InterruptedException {
        List<String> got = WsConversation.converse(this.bot, path, WAIT, frames.toArray(String[]::new));
        assertEquals(String.join("\n", expected), String.join("\n", got), name);
    }
}
