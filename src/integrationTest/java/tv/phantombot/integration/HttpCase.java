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

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * One HTTP request to a throwaway bot and what the answer must hold. Header values are compared exactly, a header sent more than
 * once as its values joined by {@code ", "}; a header expected as {@code null} must be missing
 *
 * @author mcawful
 */
final class HttpCase {

    /**
     * The {@code Cache-Control} value of files that may be cached
     */
    static final String CACHED = "private, max-age=3600, no-transform";
    /**
     * The {@code Cache-Control} value of answers that must not be cached
     */
    static final String NO_STORE = "no-store, max-age=0";

    private final String name;
    private final String path;
    private String method = "GET";
    private boolean plain;
    private final Map<String, String> headers = new LinkedHashMap<>();
    private String body;
    private int status;
    private final Map<String, String> expectedHeaders = new LinkedHashMap<>();
    private String bodyStart;
    private String bodyContains;
    private Integer bodyLength;

    private HttpCase(String name, String path) {
        this.name = name;
        this.path = path;
    }

    /**
     * Starts a case
     *
     * @param name the name shown in test results
     * @param path the request path, sent as written
     * @return the case
     */
    static HttpCase request(String name, String path) {
        return new HttpCase(name, path);
    }

    /**
     * Sets the request method
     *
     * @param method the method
     * @return this case
     */
    HttpCase method(String method) {
        this.method = method;
        return this;
    }

    /**
     * Sends the request over plain HTTP even when the bot uses HTTPS
     *
     * @return this case
     */
    HttpCase plain() {
        this.plain = true;
        return this;
    }

    /**
     * Adds a request header
     *
     * @param name the header name
     * @param value the header value
     * @return this case
     */
    HttpCase header(String name, String value) {
        this.headers.put(name, value);
        return this;
    }

    /**
     * Sets the request body
     *
     * @param body the body
     * @return this case
     */
    HttpCase body(String body) {
        this.body = body;
        return this;
    }

    /**
     * Sets the expected status
     *
     * @param status the status
     * @return this case
     */
    HttpCase status(int status) {
        this.status = status;
        return this;
    }

    /**
     * Adds an expected response header
     *
     * @param name the header name
     * @param value the exact value, or {@code null} if the header must be missing
     * @return this case
     */
    HttpCase expect(String name, String value) {
        this.expectedHeaders.put(name, value);
        return this;
    }

    /**
     * Expects the {@code Content-Type} and {@code Cache-Control} headers
     *
     * @param contentType the content type
     * @param cacheControl the cache control value
     * @return this case
     */
    HttpCase type(String contentType, String cacheControl) {
        return this.expect("content-type", contentType).expect("cache-control", cacheControl);
    }

    /**
     * Expects a redirect
     *
     * @param status the redirect status
     * @param location the {@code Location} header
     * @return this case
     */
    HttpCase redirect(int status, String location) {
        return this.status(status).expect("location", location).type("text/plain", NO_STORE);
    }

    /**
     * Expects the body to start with a text
     *
     * @param start the text
     * @return this case
     */
    HttpCase bodyStart(String start) {
        this.bodyStart = start;
        return this;
    }

    /**
     * Expects the body to contain a text
     *
     * @param text the text
     * @return this case
     */
    HttpCase bodyContains(String text) {
        this.bodyContains = text;
        return this;
    }

    /**
     * Expects the body to have a length
     *
     * @param length the length in bytes
     * @return this case
     */
    HttpCase bodyLength(int length) {
        this.bodyLength = length;
        return this;
    }

    /**
     * Sends the request to a bot and checks the answer
     *
     * @param bot the bot
     * @param replace turns expected values that hold the bot's address into their final form
     * @throws IOException if the request fails
     * @throws InterruptedException if interrupted
     */
    void check(ThrowawayBot bot, Function<String, String> replace) throws IOException, InterruptedException {
        URI uri = this.plain ? bot.plainUri(this.path) : bot.uri(this.path);
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10))
                .method(this.method, this.body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(this.body, StandardCharsets.UTF_8));
        this.headers.forEach(builder::header);
        HttpResponse<byte[]> response = bot.client().send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());

        String where = this.name + " (" + this.method + " " + this.path + ")";
        assertEquals(this.status, response.statusCode(), where + ": status");
        this.expectedHeaders.forEach((header, value) -> {
            List<String> values = response.headers().allValues(header);
            assertEquals(value == null ? null : replace.apply(value), values.isEmpty() ? null : String.join(", ", values), where + ": " + header);
        });
        String text = new String(response.body(), StandardCharsets.UTF_8);
        if (this.bodyStart != null) {
            assertTrue(text.startsWith(this.bodyStart), where + ": body starts with " + this.bodyStart + " but is "
                    + text.substring(0, Math.min(80, text.length())));
        }
        if (this.bodyContains != null) {
            assertTrue(text.contains(this.bodyContains), where + ": body contains " + this.bodyContains);
        }
        if (this.bodyLength != null) {
            assertEquals(this.bodyLength.intValue(), response.body().length, where + ": body length");
        }
    }

    @Override
    public String toString() {
        return this.name;
    }
}
