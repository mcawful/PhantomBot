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
import static tv.phantombot.integration.HttpCase.request;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Checks a bot that serves HTTPS with its own self-signed certificate: pages over HTTPS, and plain HTTP on the same port, which
 * is sent to HTTPS except for the few paths allowed without it
 *
 * @author mcawful
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class HttpsIT {

    private static final String HTML = "text/html; charset=UTF-8";
    private static final String BASIC = Base64.getEncoder().encodeToString(
            (ThrowawayBot.PANEL_USER + ":" + ThrowawayBot.panelPasswordDigest()).getBytes(StandardCharsets.UTF_8));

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
}
