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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static tv.phantombot.integration.HttpCase.CACHED;
import static tv.phantombot.integration.HttpCase.NO_STORE;
import static tv.phantombot.integration.HttpCase.request;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.DosFileAttributeView;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import java.util.zip.InflaterInputStream;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Checks what the web server answers over plain HTTP: files, caching, ranges, compression, the panel, Song Requests, Bot Setup and
 * OAuth sign-in, the API paths and requests that must be refused
 *
 * @author mcawful
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class WebPagesIT {

    private static final String HTML = "text/html; charset=UTF-8";
    private static final String TEXT = "text/plain";
    private static final String LOGO = "/common/images/logo.png";
    private static final String HIDDEN = "/common/.hidden.txt";
    // Large enough to be sent in many pieces
    private static final String JQUERY = "/panel/vendors/jquery/jquery.min.js";
    private static final String BASIC = "Basic " + base64(ThrowawayBot.PANEL_USER + ":" + ThrowawayBot.panelPasswordDigest());
    private static final String WRONG = "Basic " + base64(ThrowawayBot.PANEL_USER + ":nope");
    private static final String TO_LOGIN = "/panel/login/?kickback=";
    private static final String SETUP_LOGIN = "/panel/login/?message=A+login+for+the+Setup+page+is+available+in+the+console&kickback=%2Fsetup%2F";

    private ThrowawayBot bot;
    private long logoSize;

    @BeforeAll
    void startBot() throws IOException, InterruptedException {
        this.logoSize = Files.size(Paths.get("resources", "web", LOGO.substring(1)));
        this.bot = ThrowawayBot.start(Map.of());
        // Hidden by its name on Linux and macOS, and by its attribute on Windows
        Path hidden = this.bot.folder().resolve("web" + HIDDEN);
        Files.writeString(hidden, "hidden");
        DosFileAttributeView dos = Files.getFileAttributeView(hidden, DosFileAttributeView.class);
        if (dos != null) {
            dos.setHidden(true);
        }
    }

    @AfterAll
    void stopBot() throws IOException, InterruptedException {
        if (this.bot != null) {
            this.bot.close();
        }
    }

    private static String base64(String text) {
        return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    private static Stream<HttpCase> cases() {
        String login = "user=" + ThrowawayBot.PANEL_USER + "&pass=" + ThrowawayBot.panelPasswordDigest();
        String form = "application/x-www-form-urlencoded";
        return Stream.of(
                // Files that need no sign-in
                request("root", "/").status(200).type(HTML, CACHED).bodyStart("<!--"),
                request("root gzip", "/").header("Accept-Encoding", "gzip").status(200).type(HTML, CACHED).expect("content-encoding", "gzip"),
                request("index", "/index.html").status(200).type(HTML, CACHED),
                request("presence", "/presence").header("Origin", "http://x.test").status(200).type(TEXT, NO_STORE)
                        .expect("access-control-allow-origin", "http://x.test").bodyStart("PBok").bodyLength(4),
                request("sslcheck", "/sslcheck").status(200).type(TEXT, NO_STORE).bodyStart("false"),
                request("sslcheck behind a proxy", "/sslcheck").header("X-Forwarded-Host", "a.test").status(200).bodyStart("true"),
                request("passkeycheck on localhost", "/passkeycheck").header("Host", "localhost").status(200).type(TEXT, NO_STORE).bodyStart("true"),
                request("passkeycheck on an address", "/passkeycheck").status(200).bodyStart("false"),
                request("passkeycheck behind a proxy", "/passkeycheck").header("X-Forwarded-Host", "a.test").status(200).bodyStart("true"),
                // Served once the bot has a Twitch login
                request("wsConfig without a Twitch login", "/common/js/wsConfig.js").status(404).type(HTML, NO_STORE),
                request("image", LOGO).status(200).type("image/png", CACHED).expect("content-encoding", "identity").expect("accept-ranges", "bytes"),
                request("image not compressed", LOGO).header("Accept-Encoding", "gzip").status(200).expect("content-encoding", "identity"),
                request("stylesheet compressed", "/common/css/bootstrap.min.css").header("Accept-Encoding", "gzip").status(200)
                        .type("text/css; charset=UTF-8", CACHED).expect("content-encoding", "gzip"),
                request("any encoding", JQUERY).header("Accept-Encoding", "*").status(200).expect("content-encoding", "snappy"),
                request("font", "/panel/vendors/bootstrap/fonts/glyphicons-halflings-regular.woff2").status(200).type("font/woff2", CACHED),
                request("range", LOGO).header("Range", "bytes=0-9").status(206).expect("content-range", "bytes 0-9/{size}").bodyLength(10),
                request("range suffix", LOGO).header("Range", "bytes=-5").status(206).expect("content-range", "bytes {size-5}-{size-1}/{size}").bodyLength(5),
                request("range past the end", LOGO).header("Range", "bytes=99999999-").status(416).expect("content-range", "bytes */{size}"),
                request("not modified since", LOGO).header("If-Modified-Since", "Fri, 01 Jan 2100 00:00:00 GMT").status(304),
                request("not modified, any tag", LOGO).header("If-None-Match", "*").status(304),
                request("head", LOGO).method("HEAD").status(200).type("image/png", CACHED).bodyLength(0),
                request("missing file", "/common/nope.js").errorPage(404, "Not Found"),
                request("missing file, head", "/common/nope.js").method("HEAD").errorPage(404, "Not Found"),
                request("missing file, gzip", "/common/nope.js").header("Accept-Encoding", "gzip").errorPage(404, "Not Found")
                        .expect("content-encoding", "gzip"),
                request("folder without an index page", "/common/js").errorPage(404, "Not Found"),
                request("hidden file", HIDDEN).errorPage(403, "Forbidden"),
                request("favicon", "/favicon.ico").status(200).type("image/x-icon", CACHED),
                request("login page", "/panel/login/").status(200).type(HTML, CACHED).bodyStart("<!DOCTYPE html>"),
                request("login page index", "/panel/login/index.html").status(200).type(HTML, CACHED),
                request("panel stylesheet", "/panel/css/style.css").status(200).type("text/css; charset=UTF-8", CACHED),
                // The panel
                request("panel, not signed in", "/panel/").redirect(303, TO_LOGIN + "%2Fpanel%2F"),
                request("panel, password", "/panel/").header("Authorization", BASIC).status(200).type(HTML, NO_STORE).bodyStart("<!--"),
                request("panel, cookie", "/panel/").header("Cookie", "panellogin=" + BASIC.substring(6)).status(200).type(HTML, NO_STORE),
                request("panel, wrong password", "/panel/").header("Authorization", WRONG).redirect(303, TO_LOGIN + "%2Fpanel%2F"),
                request("panel, bad base64", "/panel/").header("Authorization", "Basic %%%").redirect(303, TO_LOGIN + "%2Fpanel%2F"),
                request("panel, no colon", "/panel/").header("Authorization", "Basic " + base64("nocolon")).redirect(303, TO_LOGIN + "%2Fpanel%2F"),
                request("panel index, password", "/panel/index.html").header("Authorization", BASIC).status(200).type(HTML, NO_STORE),
                request("panel with a query", "/panel/?a=1&b=two%20x").redirect(303, TO_LOGIN + "%2Fpanel%2F%3Fa%3D1%26b%3Dtwo%2520x"),
                request("path starting with panel", "/panelx").redirect(303, TO_LOGIN + "%2Fpanelx"),
                request("path starting with panel, password", "/panelx").header("Authorization", BASIC).status(404),
                // Song Requests
                request("ytplayer, not signed in", "/ytplayer/").redirect(303, TO_LOGIN + "%2Fytplayer%2F"),
                request("ytplayer, password", "/ytplayer/").header("Authorization", BASIC).status(200).type(HTML, NO_STORE),
                request("ytplayer config without a Twitch login", "/ytplayer/js/playerConfig.js").header("Authorization", BASIC).status(404),
                request("playlist config without a Twitch login", "/playlist/js/playerConfig.js").status(404).type(HTML, NO_STORE),
                // Bot Setup and OAuth
                request("setup, not signed in", "/setup/").redirect(303, SETUP_LOGIN),
                request("setup, password", "/setup/").header("Authorization", BASIC).status(200).type(HTML, NO_STORE).bodyStart("<!DOCTYPE html>"),
                request("setup, wrong password", "/setup/").header("Authorization", WRONG).redirect(303, SETUP_LOGIN),
                request("oauth, not signed in", "/oauth/").redirect(303, TO_LOGIN + "%2Foauth%2F"),
                request("oauth, password", "/oauth/").header("Authorization", BASIC).status(200).type(HTML, NO_STORE),
                request("oauth broadcaster, not signed in", "/oauth/broadcaster").redirect(303, TO_LOGIN + "%2Foauth%2Fbroadcaster"),
                request("setup, put", "/setup/x").method("PUT").header("Authorization", BASIC).errorPage(405, "Method Not Allowed"),
                request("oauth, delete", "/oauth/x").method("DELETE").header("Authorization", BASIC).errorPage(405, "Method Not Allowed"),
                // Passkey sign-in
                request("passkey, unknown path", "/panel/login/passkey/nope").method("POST").errorPage(404, "Not Found"),
                request("passkey options, get", "/panel/login/passkey/options").errorPage(405, "Method Not Allowed"),
                // API paths
                request("authcheck, no token", "/authcheck").errorPage(401, "Unauthorized"),
                request("authcheck, token header", "/authcheck").header("webauth", ThrowawayBot.WEBAUTH).status(200).type(TEXT, NO_STORE).bodyStart("PBok"),
                request("authcheck, token parameter", "/authcheck?webauth=" + ThrowawayBot.WEBAUTH).status(200).bodyStart("PBok"),
                request("authcheck, wrong token", "/authcheck").header("webauth", "x").status(401),
                request("authcheck, wrong password", "/authcheck").header("password", "x").status(401),
                request("authcheck, read-only token", "/authcheck").header("webauth", ThrowawayBot.WEBAUTHRO).status(401),
                request("authcheck, head", "/authcheck").method("HEAD").header("webauth", ThrowawayBot.WEBAUTH).status(200).bodyLength(0),
                request("authcheck, post", "/authcheck").method("POST").header("webauth", ThrowawayBot.WEBAUTH).errorPage(405, "Method Not Allowed"),
                request("dbquery, no token", "/dbquery?table=settings").status(401),
                request("dbquery, missing table", "/dbquery?table=settings&getKeys=true").header("webauth", ThrowawayBot.WEBAUTH).status(400)
                        .type("application/json", NO_STORE).bodyStart("{\"error\":\"table does not exist\"}"),
                request("lang list", "/lang").header("webauth", ThrowawayBot.WEBAUTH).status(200).type(TEXT, NO_STORE)
                        .bodyContains("commands-customCommands.json"),
                request("get-lang list", "/get-lang").header("webauth", ThrowawayBot.WEBAUTH).status(200).bodyContains("commands-customCommands.json"),
                request("logs list", "/logs/").header("webauth", ThrowawayBot.WEBAUTH).status(200).type(TEXT, NO_STORE).bodyContains("core-error"),
                request("inistore", "/inistore/settings.ini").header("webauth", ThrowawayBot.WEBAUTH).status(200).type(TEXT, NO_STORE),
                request("inistore without a file name", "/inistore/").header("webauth", ThrowawayBot.WEBAUTH).errorPage(404, "Not Found"),
                request("token on a file", "/common/js/wsConfig.js").header("webauth", "x").redirect(303, "/dbquery"),
                // Refused
                request("addons marquee", "/addons?marquee=1").status(404),
                request("config folder", "/config/audio-hooks/").status(404),
                request("dot segments", "/common/../config/botlogin.txt").empty(400),
                request("encoded dot segments", "/common/%2e%2e/config/botlogin.txt").empty(400),
                request("encoded slashes", "/common%2fjs%2fwsConfig.js").empty(400),
                request("malformed escape", "/%zz").raw().empty(400),
                request("malformed escape in the panel", "/panel/%zz").raw().empty(400),
                request("cut-off escape", "/%").raw().empty(400),
                request("encoded letter", "/%70resence").status(404),
                request("put", "/").method("PUT").errorPage(405, "Method Not Allowed"),
                request("options", "/").method("OPTIONS").status(405),
                request("websocket path over HTTP", "/ws/panel").errorPage(400, "Bad Request"),
                // Login form
                request("login form", "/panel/login").method("POST").header("Content-Type", form).body(login + "&kickback=%2Fpanel%2Fx")
                        .redirect(303, "/panel/x").expect("set-cookie", "panellogin=" + BASIC.substring(6) + "; SameSite=Lax; HttpOnly; Path=/"),
                request("login form, wrong password", "/panel/login").method("POST").header("Content-Type", form).body("user=admin&pass=nope")
                        .redirect(303, "/panel").expect("set-cookie", "panellogin=" + base64("admin:nope") + "; SameSite=Lax; HttpOnly; Path=/"),
                request("logout", "/panel/login?logout=true").redirect(303, "/panel")
                        .expect("set-cookie", "panellogin=; SameSite=Lax; HttpOnly; expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=/"),
                request("login form too large", "/panel/login").method("POST").body("x".repeat(70000)).errorPage(413, "Request Entity Too Large")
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
        httpCase.check(this.bot, value -> value.replace("{size-5}", Long.toString(this.logoSize - 5))
                .replace("{size-1}", Long.toString(this.logoSize - 1)).replace("{size}", Long.toString(this.logoSize)));
    }

    private static Stream<Arguments> encodings() {
        return Stream.of(
                Arguments.of("gzip", "gzip", "gzip"),
                Arguments.of("deflate", "deflate", "deflate"),
                Arguments.of("gzip and deflate", "gzip, deflate", "gzip"),
                Arguments.of("upper case, which Netty does not match", "GZIP", null),
                Arguments.of("nothing asked for", null, null),
                Arguments.of("only br", "br", null),
                Arguments.of("identity", "identity", null)
        );
    }

    /**
     * Sends a text file with each {@code Accept-Encoding}, and checks that it is compressed only when the client asked for gzip or
     * deflate, and that the body, unpacked, equals the file
     *
     * @param name the case name
     * @param acceptEncoding the {@code Accept-Encoding} sent; {@code null} for none
     * @param encoding the {@code Content-Encoding} expected; {@code null} for none
     * @throws IOException if the request fails
     * @throws InterruptedException if interrupted
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("encodings")
    void compressesOnlyWhenAskedFor(String name, String acceptEncoding, String encoding) throws IOException, InterruptedException {
        byte[] file = Files.readAllBytes(this.bot.folder().resolve("web" + JQUERY));
        HttpResponse<byte[]> response = this.get(acceptEncoding, null);

        assertEquals(200, response.statusCode(), name + ": status");
        assertEquals(List.of("Accept-Encoding"), response.headers().allValues("vary"), name + ": vary");
        assertEquals(encoding == null ? List.of() : List.of(encoding), response.headers().allValues("content-encoding"), name + ": content-encoding");
        if (encoding == null) {
            assertEquals(List.of(Integer.toString(file.length)), response.headers().allValues("content-length"), name + ": content-length");
        }
        assertArrayEquals(file, unpack(response.body(), encoding), name + ": body");
    }

    /**
     * Checks that a range of a text file is sent as it is, even when the client asked for compression
     *
     * @param acceptEncoding the {@code Accept-Encoding} sent
     * @throws IOException if the request fails
     * @throws InterruptedException if interrupted
     */
    @ParameterizedTest(name = "range with {0}")
    @ValueSource(strings = {"gzip", "deflate"})
    void sendsRangesUncompressed(String acceptEncoding) throws IOException, InterruptedException {
        byte[] file = Files.readAllBytes(this.bot.folder().resolve("web" + JQUERY));
        HttpResponse<byte[]> response = this.get(acceptEncoding, "bytes=100-20099");

        assertEquals(206, response.statusCode());
        assertEquals(List.of("Accept-Encoding"), response.headers().allValues("vary"));
        assertEquals(List.of("identity"), response.headers().allValues("content-encoding"));
        assertEquals(List.of("bytes 100-20099/" + file.length), response.headers().allValues("content-range"));
        assertArrayEquals(Arrays.copyOfRange(file, 100, 20100), response.body());
    }

    private HttpResponse<byte[]> get(String acceptEncoding, String range) throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(this.bot.uri(JQUERY)).timeout(Duration.ofSeconds(10));
        if (acceptEncoding != null) {
            builder.header("Accept-Encoding", acceptEncoding);
        }
        if (range != null) {
            builder.header("Range", range);
        }
        return this.bot.client().send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private static byte[] unpack(byte[] body, String encoding) throws IOException {
        if (encoding == null) {
            return body;
        }
        try (InputStream in = encoding.equals("gzip") ? new GZIPInputStream(new ByteArrayInputStream(body))
                : new InflaterInputStream(new ByteArrayInputStream(body))) {
            return in.readAllBytes();
        }
    }
}
