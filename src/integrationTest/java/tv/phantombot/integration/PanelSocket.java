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

import java.io.IOException;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Predicate;

import org.json.JSONObject;

/**
 * A connection to a throwaway bot's panel socket, signed in with a token or by its handshake, that sends requests and waits
 * for their replies
 *
 * @author mcawful
 */
final class PanelSocket implements WebSocket.Listener, AutoCloseable {

    private final BlockingQueue<JSONObject> messages = new LinkedBlockingQueue<>();
    private final StringBuilder partial = new StringBuilder();
    private final CompletableFuture<Integer> closed = new CompletableFuture<>();
    private WebSocket socket;

    private PanelSocket() {
    }

    /**
     * Opens the panel socket and signs in with a token
     *
     * @param bot the bot
     * @param token the token
     * @return the connection, once the bot has answered the sign-in
     * @throws IOException if the connection fails or the sign-in is not answered
     * @throws InterruptedException if interrupted
     */
    static PanelSocket open(ThrowawayBot bot, String token) throws IOException, InterruptedException {
        return open(bot, token, Map.of());
    }

    /**
     * Opens the panel socket with handshake headers, such as {@code Authorization}, {@code Cookie} and {@code Origin}, and signs in
     *
     * @param bot the bot
     * @param token the token sent in the first frame; a connection signed in by its handshake accepts any
     * @param headers the handshake headers
     * @return the connection, once the bot has accepted the sign-in
     * @throws IOException if the connection fails or the sign-in is refused or not answered
     * @throws InterruptedException if interrupted
     */
    static PanelSocket open(ThrowawayBot bot, String token, Map<String, String> headers) throws IOException, InterruptedException {
        PanelSocket panel = connect(bot, headers);
        JSONObject answer = panel.authenticate(token);
        if (!"true".equals(answer.getString("authresult"))) {
            panel.close();
            throw new IOException("The sign-in was refused: " + answer);
        }
        return panel;
    }

    /**
     * Opens the panel socket without signing in
     *
     * @param bot the bot
     * @param headers the handshake headers
     * @return the connection
     * @throws IOException if the connection fails
     * @throws InterruptedException if interrupted
     */
    static PanelSocket connect(ThrowawayBot bot, Map<String, String> headers) throws IOException, InterruptedException {
        return connect(bot, "/ws/panel", headers);
    }

    /**
     * Opens a websocket path of the bot without signing in
     *
     * @param bot the bot
     * @param path the websocket path
     * @param headers the handshake headers
     * @return the connection
     * @throws IOException if the connection fails
     * @throws InterruptedException if interrupted
     */
    static PanelSocket connect(ThrowawayBot bot, String path, Map<String, String> headers) throws IOException, InterruptedException {
        PanelSocket panel = new PanelSocket();
        try {
            WebSocket.Builder builder = bot.client().newWebSocketBuilder();
            headers.forEach(builder::header);
            panel.socket = builder.buildAsync(bot.wsUri(path), panel).get(10, TimeUnit.SECONDS);
        } catch (ExecutionException | TimeoutException ex) {
            throw new IOException("Can not open " + path, ex);
        }
        return panel;
    }

    /**
     * Sends the sign-in frame and returns the answer
     *
     * @param token the token
     * @return the answer, with {@code authresult}
     * @throws IOException if the sign-in is not answered
     * @throws InterruptedException if interrupted
     */
    JSONObject authenticate(String token) throws IOException, InterruptedException {
        JSONObject answer = this.send(new JSONObject().put("authenticate", token), Duration.ofSeconds(10));
        if (answer == null || !answer.has("authresult")) {
            this.close();
            throw new IOException("The sign-in was not answered: " + answer);
        }
        return answer;
    }

    /**
     * Sends a request and returns the {@code results} of its reply, skipping messages that are not the reply
     *
     * @param key the request key, such as {@code panelUser}
     * @param request the request; {@code key} is set to the query ID
     * @return the {@code results} value, or {@code null} if the bot did not answer within 10 seconds
     * @throws IOException if the request can not be sent
     * @throws InterruptedException if interrupted
     */
    Object query(String key, JSONObject request) throws IOException, InterruptedException {
        String id = key + "-" + System.nanoTime();
        JSONObject answer = this.send(request.put(key, id), Duration.ofSeconds(10));
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (answer != null && !id.equals(answer.optString("query_id")) && System.nanoTime() < deadline) {
            answer = this.messages.poll(Math.max(1L, (deadline - System.nanoTime()) / 1000000L), TimeUnit.MILLISECONDS);
        }
        return answer == null || !id.equals(answer.optString("query_id")) ? null : answer.get("results");
    }

    /**
     * Sends a frame and returns the next message from the bot
     *
     * @param frame the frame
     * @param wait how long to wait for a message
     * @return the message, or {@code null} if none came in time
     * @throws IOException if the frame can not be sent
     * @throws InterruptedException if interrupted
     */
    JSONObject send(JSONObject frame, Duration wait) throws IOException, InterruptedException {
        try {
            this.socket.sendText(frame.toString(), true).get(5, TimeUnit.SECONDS);
        } catch (ExecutionException | TimeoutException ex) {
            throw new IOException("Can not send " + frame, ex);
        }
        return this.messages.poll(wait.toMillis(), TimeUnit.MILLISECONDS);
    }

    /**
     * Waits for a message with a query ID, skipping the others
     *
     * @param queryId the query ID
     * @param wait how long to wait
     * @return the message, or {@code null} if none came in time
     * @throws InterruptedException if interrupted
     */
    JSONObject waitFor(String queryId, Duration wait) throws InterruptedException {
        return this.waitFor(message -> queryId.equals(message.optString("query_id")), wait);
    }

    /**
     * Waits for a message that matches, skipping the others
     *
     * @param match which message to wait for
     * @param wait how long to wait
     * @return the message, or {@code null} if none came in time
     * @throws InterruptedException if interrupted
     */
    JSONObject waitFor(Predicate<JSONObject> match, Duration wait) throws InterruptedException {
        long deadline = System.nanoTime() + wait.toNanos();
        while (System.nanoTime() < deadline) {
            JSONObject message = this.messages.poll(Math.max(1L, (deadline - System.nanoTime()) / 1000000L), TimeUnit.MILLISECONDS);
            if (message != null && match.test(message)) {
                return message;
            }
        }
        return null;
    }

    /**
     * Sends a frame without waiting for a message
     *
     * @param frame the frame
     * @throws IOException if the frame can not be sent
     * @throws InterruptedException if interrupted
     */
    void post(JSONObject frame) throws IOException, InterruptedException {
        try {
            this.socket.sendText(frame.toString(), true).get(5, TimeUnit.SECONDS);
        } catch (ExecutionException | TimeoutException ex) {
            throw new IOException("Can not send " + frame, ex);
        }
    }

    /**
     * Waits until the bot closes the connection
     *
     * @param wait how long to wait
     * @return the close code, or {@code null} if the connection was not closed in time
     * @throws InterruptedException if interrupted
     */
    Integer closeCode(Duration wait) throws InterruptedException {
        try {
            return this.closed.get(wait.toMillis(), TimeUnit.MILLISECONDS);
        } catch (ExecutionException | TimeoutException ex) {
            return null;
        }
    }

    /**
     * Collects a text message once it is complete
     */
    @Override
    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
        this.partial.append(data);
        if (last) {
            this.messages.add(new JSONObject(this.partial.toString()));
            this.partial.setLength(0);
        }
        webSocket.request(1);
        return null;
    }

    /**
     * Records the close code sent by the bot
     */
    @Override
    public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
        this.closed.complete(statusCode);
        return null;
    }

    /**
     * Closes the connection
     */
    @Override
    public void close() {
        if (this.socket != null) {
            this.socket.abort();
        }
    }
}
