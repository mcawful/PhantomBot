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

import static tv.phantombot.integration.HttpCase.CACHED;
import static tv.phantombot.integration.HttpCase.NO_STORE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static tv.phantombot.integration.HttpCase.request;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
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
 * Checks a bot that serves HTTPS with its own self-signed certificate: pages over HTTPS, and plain HTTP on the same port, which
 * is sent to HTTPS except for the few paths allowed without it. Websockets without TLS are refused the same way
 *
 * @author mcawful
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class HttpsIT {

    private static final String HTML = "text/html; charset=UTF-8";
    private static final String BASIC = Base64.getEncoder().encodeToString(
            (ThrowawayBot.PANEL_USER + ":" + ThrowawayBot.panelPasswordDigest()).getBytes(StandardCharsets.UTF_8));
    private static final String AUTH_READ = "{\"authresult\":\"true\",\"authtype\":\"read\"}";
    private static final String SIGN_IN = "{\"authenticate\":\"" + ThrowawayBot.WEBAUTH + "\"}";

    private ThrowawayBot bot;

    @BeforeAll
    void startBot() throws IOException, InterruptedException {
        this.bot = ThrowawayBot.start(Map.of("usehttps", "true"));
    }

    @AfterAll
    void stopBot() throws IOException, InterruptedException {
        if (this.bot != null) {
            this.bot.close();
        }
    }

    private static Stream<HttpCase> cases() {
        return Stream.of(
                request("root", "/").status(200).type(HTML, CACHED).bodyStart("<!--"),
                request("panel, password", "/panel/").header("Authorization", "Basic " + BASIC).status(200).type(HTML, NO_STORE),
                request("sslcheck", "/sslcheck").status(200).bodyStart("true"),
                request("passkeycheck with the self-signed certificate", "/passkeycheck").status(200).bodyStart("false"),
                request("login form", "/panel/login").method("POST").body("user=admin&pass=" + ThrowawayBot.panelPasswordDigest())
                        .redirect(303, "/panel").expect("set-cookie", "panellogin=" + BASIC + "; Secure; SameSite=Lax; HttpOnly; Path=/"),
                request("plain root", "/").plain().redirect(301, "https://127.0.0.1:{port}/"),
                request("plain panel", "/panel/").plain().header("Authorization", "Basic " + BASIC).redirect(301, "https://127.0.0.1:{port}/panel/"),
                request("plain login form", "/panel/login").plain().method("POST").body("user=admin&pass=x")
                        .redirect(301, "https://127.0.0.1:{port}/panel/login"),
                request("plain presence", "/presence").plain().status(200).bodyStart("PBok"),
                request("plain alerts page", "/alerts/index.html").plain().status(200).type(HTML, CACHED),
                request("plain sslcheck behind a proxy", "/sslcheck").plain().header("X-Forwarded-Host", "a.test").status(200).bodyStart("true"),
                request("plain dot segments", "/common/../config/botlogin.txt").plain().status(400),
                request("plain root with an origin", "/").plain().header("Origin", "http://x.test").redirect(301, "https://127.0.0.1:{port}/")
                        .expect("access-control-allow-origin", "http://x.test"),
                request("plain without a host", "/").noHost().errorPage(403, "Forbidden", "HTTPS Required")
        );
    }

    /**
     * Sends each request and checks the answer
     *
     * @param httpCase the request and its expected answer
     * @throws IOException if the request fails
     * @throws InterruptedException if interrupted
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void answers(HttpCase httpCase) throws IOException, InterruptedException {
        httpCase.check(this.bot, value -> value.replace("{port}", Integer.toString(this.bot.port())));
    }

    private static Stream<Arguments> websockets() {
        return Stream.of(
                Arguments.of("panel", false, Map.of(), List.of(AUTH_READ)),
                Arguments.of("plain panel", true, Map.of(), List.of("{\"errors\":[{\"status\":\"426\",\"title\":\"Upgrade Required\","
                        + "\"detail\":\"WSS Required\"}]}", "[close 1008]")),
                Arguments.of("plain panel behind a proxy", true, Map.of("X-Forwarded-Host", "a.test"), List.of(AUTH_READ)),
                // Allowed without TLS; it has no handler until the bot has a Twitch login
                Arguments.of("plain alerts", true, Map.of(), List.of("{\"errors\":[{\"status\":\"404\",\"title\":\"URI Path Not Found\","
                        + "\"detail\":\"The URI path '/ws/alertspolls' does not have a valid handler\"}]}", "[close 1008]"))
        );
    }

    /**
     * Opens a websocket over TLS or without it, signs in, and checks everything the bot answers
     *
     * @param name the case name
     * @param plain whether the connection is made without TLS
     * @param headers the handshake headers
     * @param expected what must happen, in order
     * @throws InterruptedException if interrupted
     */
    @ParameterizedTest(name = "websocket, {0}")
    @MethodSource("websockets")
    void answersWebsockets(String name, boolean plain, Map<String, String> headers, List<String> expected) throws InterruptedException {
        String path = name.endsWith("alerts") ? "/ws/alertspolls" : "/ws/panel";
        URI uri = plain ? URI.create("ws://127.0.0.1:" + this.bot.port() + path) : this.bot.wsUri(path);
        List<String> got = WsConversation.converse(this.bot, uri, headers, Duration.ofMillis(1500), SIGN_IN);
        assertEquals(String.join("\n", expected), String.join("\n", got), name);
    }
}
