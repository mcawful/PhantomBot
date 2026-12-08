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
package tv.phantombot.web.server;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.handler.codec.http.DefaultHttpRequest;
import io.netty.handler.codec.http.HttpMethod;
import io.netty.handler.codec.http.HttpRequest;
import io.netty.handler.codec.http.HttpVersion;

/**
 * Tests that the request log leaves out the API credentials
 *
 * @author mcawful
 */
class RequestLoggerTest {

    /**
     * The {@code webauth} and {@code password} headers and the {@code webauth} query value are redacted; other headers and query values
     * are kept
     */
    @Test
    void redactsApiCredentials() throws IOException {
        String marker = UUID.randomUUID().toString();
        HttpRequest request = new DefaultHttpRequest(HttpVersion.HTTP_1_1, HttpMethod.GET,
                "/dbquery?table=" + marker + "&WebAuth=query-secret&key=b");
        request.headers().set("webauth", "header-secret");
        request.headers().set("Password", "password-secret");
        request.headers().set("x-other", "visible");

        EmbeddedChannel channel = new EmbeddedChannel(new RequestLogger());
        channel.writeInbound(request);
        channel.finishAndReleaseAll();

        String log = read(marker);
        assertTrue(log.contains("URI: /dbquery?table=" + marker + "&WebAuth=<REDACTED>&key=b"), log);
        assertTrue(log.contains("webauth: <REDACTED>"), log);
        assertTrue(log.contains("Password: <REDACTED>"), log);
        assertTrue(log.contains("x-other: visible"), log);
        assertFalse(log.contains("secret"), log);
    }

    /**
     * Returns the logged request that holds the marker
     *
     * @param marker the marker
     * @return the request's entry
     */
    private static String read(String marker) throws IOException {
        try (Stream<Path> files = Files.list(Paths.get("./logs/request"))) {
            for (Path file : files.toList()) {
                String text = Files.readString(file, StandardCharsets.UTF_8);
                int at = text.indexOf(marker);
                if (at >= 0) {
                    int start = text.lastIndexOf("=== HTTP REQUEST ===", at);
                    int end = text.indexOf("=== HTTP REQUEST ===", text.indexOf('\n', at));
                    return text.substring(start, end < 0 ? text.length() : end);
                }
            }
        }
        return "";
    }
}
