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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.zip.GZIPInputStream;

/**
 * One HTTP request to a throwaway bot and what the answer must hold. Header values are compared exactly, a header sent more than
 * once as its values joined by {@code ", "}; a header expected as {@code null} must be missing. A gzip body is unpacked before the
 * body text is checked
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
    private boolean raw;
    private boolean noHost;
    private final Map<String, String> headers = new LinkedHashMap<>();
    private String body;
    private int status;
    private final Map<String, String> expectedHeaders = new LinkedHashMap<>();
    private String bodyStart;
    private String bodyContains;
    private String bodyExact;
    private boolean exactLength;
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
     * Sends the request as written over a plain socket, for paths the HTTP client refuses. The bot must answer over plain HTTP
     *
     * @return this case
     */
    HttpCase raw() {
        this.raw = true;
        this.plain = true;
        return this;
    }

    /**
     * Sends the request over a plain socket as HTTP/1.0 with no {@code Host} header
     *
     * @return this case
     */
    HttpCase noHost() {
        this.noHost = true;
        return this.raw();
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
     * Expects the server's error page: the status, the HTML type, no caching, and the body {@code "<code> <reason>"} with its length
     *
     * @param status the status
     * @param reason the reason text
     * @return this case
     */
    HttpCase errorPage(int status, String reason) {
        return this.errorPage(status, reason, null);
    }

    /**
     * Expects the server's error page with a detail after the reason
     *
     * @param status the status
     * @param reason the reason text
     * @param detail the detail, or {@code null} for none
     * @return this case
     */
    HttpCase errorPage(int status, String reason, String detail) {
        return this.status(status).type("text/html; charset=UTF-8", NO_STORE)
                .exactBody(status + " " + reason + (detail == null ? "" : "<br /><br />" + detail));
    }

    /**
     * Expects an empty answer with no {@code Content-Type} or {@code Cache-Control}
     *
     * @param status the status
     * @return this case
     */
    HttpCase empty(int status) {
        return this.status(status).expect("content-type", null).expect("cache-control", null).bodyLength(0);
    }

    /**
     * Expects the whole body, and a {@code Content-Length} that matches it: the size received, or for {@code HEAD} the size of
     * {@code exact}
     *
     * @param exact the body
     * @return this case
     */
    private HttpCase exactBody(String exact) {
        this.bodyExact = exact;
        this.exactLength = true;
        return this;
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
        Answer response = this.raw ? this.sendRaw(bot) : this.send(bot);

        String where = this.name + " (" + this.method + " " + this.path + ")";
        assertEquals(this.status, response.status(), where + ": status");
        this.expectedHeaders.forEach((header, value) -> {
            List<String> values = response.headers().getOrDefault(header, List.of());
            assertEquals(value == null ? null : replace.apply(value), values.isEmpty() ? null : String.join(", ", values), where + ": " + header);
        });
        byte[] content = response.body();
        if (response.headers().getOrDefault("content-encoding", List.of()).contains("gzip") && content.length > 0) {
            try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(content))) {
                content = in.readAllBytes();
            }
        }
        String text = new String(content, StandardCharsets.UTF_8);
        if (this.bodyExact != null) {
            assertEquals(this.method.equals("HEAD") ? "" : this.bodyExact, text, where + ": body");
        }
        if (this.exactLength) {
            int size = this.method.equals("HEAD") ? this.bodyExact.getBytes(StandardCharsets.UTF_8).length : response.body().length;
            assertEquals(List.of(Integer.toString(size)), response.headers().get("content-length"), where + ": content-length");
        }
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

    /**
     * Sends the request with the HTTP client
     *
     * @param bot the bot
     * @return the answer
     * @throws IOException if the request fails
     * @throws InterruptedException if interrupted
     */
    private Answer send(ThrowawayBot bot) throws IOException, InterruptedException {
        URI uri = this.plain ? bot.plainUri(this.path) : bot.uri(this.path);
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10))
                .method(this.method, this.body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(this.body, StandardCharsets.UTF_8));
        this.headers.forEach(builder::header);
        HttpResponse<byte[]> response = bot.client().send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
        Map<String, List<String>> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        headers.putAll(response.headers().map());
        return new Answer(response.statusCode(), headers, response.body());
    }

    /**
     * Sends the request as written over a plain socket and reads the answer until the server closes the connection
     *
     * @param bot the bot
     * @return the answer
     * @throws IOException if the request fails
     */
    private Answer sendRaw(ThrowawayBot bot) throws IOException {
        StringBuilder request = new StringBuilder(this.method).append(' ').append(this.path);
        if (this.noHost) {
            request.append(" HTTP/1.0\r\n");
        } else {
            request.append(" HTTP/1.1\r\nHost: 127.0.0.1:").append(bot.port()).append("\r\nConnection: close\r\n");
        }
        this.headers.forEach((header, value) -> request.append(header).append(": ").append(value).append("\r\n"));
        byte[] content = this.body == null ? new byte[0] : this.body.getBytes(StandardCharsets.UTF_8);
        if (content.length > 0) {
            request.append("Content-Length: ").append(content.length).append("\r\n");
        }
        request.append("\r\n");

        byte[] answer;
        try (Socket socket = new Socket("127.0.0.1", bot.port())) {
            socket.setSoTimeout(10000);
            OutputStream out = socket.getOutputStream();
            out.write(request.toString().getBytes(StandardCharsets.ISO_8859_1));
            out.write(content);
            out.flush();
            answer = socket.getInputStream().readAllBytes();
        }

        int end = indexOf(answer, "\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1), 0);
        String[] lines = new String(answer, 0, end < 0 ? answer.length : end, StandardCharsets.ISO_8859_1).split("\r\n");
        int status = Integer.parseInt(lines[0].split(" ")[1]);
        Map<String, List<String>> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (int i = 1; i < lines.length; i++) {
            int colon = lines[i].indexOf(':');
            headers.computeIfAbsent(lines[i].substring(0, colon).trim(), k -> new ArrayList<>()).add(lines[i].substring(colon + 1).trim());
        }
        byte[] rest = end < 0 ? new byte[0] : Arrays.copyOfRange(answer, end + 4, answer.length);
        if (headers.getOrDefault("transfer-encoding", List.of()).stream().anyMatch(v -> v.toLowerCase(Locale.ROOT).contains("chunked"))) {
            rest = dechunk(rest);
        }
        return new Answer(status, headers, rest);
    }

    /**
     * Finds bytes in a byte array
     *
     * @param data the bytes to search
     * @param find the bytes to find
     * @param from the index to start at
     * @return the index; -1 if not found
     */
    private static int indexOf(byte[] data, byte[] find, int from) {
        for (int i = from; i <= data.length - find.length; i++) {
            int j = 0;
            while (j < find.length && data[i + j] == find[j]) {
                j++;
            }
            if (j == find.length) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Joins the chunks of a chunked body
     *
     * @param data the body as sent
     * @return the content
     */
    private static byte[] dechunk(byte[] data) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] crlf = "\r\n".getBytes(StandardCharsets.ISO_8859_1);
        int at = 0;
        while (at < data.length) {
            int line = indexOf(data, crlf, at);
            int size = Integer.parseInt(new String(data, at, line - at, StandardCharsets.ISO_8859_1).split(";")[0].trim(), 16);
            if (size == 0) {
                break;
            }
            out.write(data, line + 2, size);
            at = line + 2 + size + 2;
        }
        return out.toByteArray();
    }

    /**
     * A status, the headers by name, and the body as received
     */
    private record Answer(int status, Map<String, List<String>> headers, byte[] body) {
    }

    @Override
    public String toString() {
        return this.name;
    }
}
