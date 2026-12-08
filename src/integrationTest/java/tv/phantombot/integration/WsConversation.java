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

import java.net.URI;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * A websocket connection to a throwaway bot that records everything that happens on it: each text message, then
 * {@code [close <code>]} when the bot closes the connection, {@code [error]} when it drops it, or
 * {@code [handshake <status>]} when it refuses the connection
 *
 * @author mcawful
 */
final class WsConversation implements WebSocket.Listener {

    private static final long FRAME_GAP_MILLIS = 250;

    private final List<String> events = Collections.synchronizedList(new ArrayList<>());
    private final CompletableFuture<Void> ended = new CompletableFuture<>();
    private final StringBuilder partial = new StringBuilder();
    private WebSocket socket;

    private WsConversation() {
    }

    /**
     * Opens a connection, sends text frames a quarter of a second apart, and records what comes back until the bot closes the
     * connection or the wait after the last frame runs out
     *
     * @param bot the bot
     * @param path the websocket path
     * @param wait how long to listen after the last frame
     * @param frames the text frames to send
     * @return what happened, in order
     * @throws InterruptedException if interrupted
     */
    static List<String> converse(ThrowawayBot bot, String path, Duration wait, String... frames) throws InterruptedException {
        return converse(bot, bot.wsUri(path), Map.of(), wait, (Object[]) frames);
    }

    /**
     * Opens a connection to an address with handshake headers, sends frames a quarter of a second apart, and records what comes
     * back until the bot closes the connection or the wait after the last frame runs out
     *
     * @param bot the bot
     * @param uri the websocket address
     * @param headers the handshake headers
     * @param wait how long to listen after the last frame
     * @param frames the frames to send: a {@link String} as a text frame, a {@code byte[]} as a binary frame
     * @return what happened, in order
     * @throws InterruptedException if interrupted
     */
    static List<String> converse(ThrowawayBot bot, URI uri, Map<String, String> headers, Duration wait, Object... frames) throws InterruptedException {
        WsConversation conversation = new WsConversation();
        try {
            WebSocket.Builder builder = bot.client().newWebSocketBuilder().connectTimeout(Duration.ofSeconds(5));
            headers.forEach(builder::header);
            conversation.socket = builder.buildAsync(uri, conversation).get(10, TimeUnit.SECONDS);
        } catch (ExecutionException ex) {
            if (ex.getCause() instanceof WebSocketHandshakeException handshake) {
                return List.of("[handshake " + handshake.getResponse().statusCode() + "]");
            }
            return List.of("[connect failed " + ex.getCause() + "]");
        } catch (TimeoutException ex) {
            return List.of("[connect timed out]");
        }

        for (Object frame : frames) {
            Thread.sleep(FRAME_GAP_MILLIS);
            if (conversation.ended.isDone()) {
                break;
            }
            try {
                (frame instanceof byte[] bytes ? conversation.socket.sendBinary(ByteBuffer.wrap(bytes), true)
                        : conversation.socket.sendText((String) frame, true)).get(5, TimeUnit.SECONDS);
            } catch (ExecutionException | TimeoutException ex) {
                break;
            }
        }
        try {
            conversation.ended.get(wait.toMillis(), TimeUnit.MILLISECONDS);
        } catch (ExecutionException | TimeoutException ex) {
            conversation.socket.abort();
        }
        synchronized (conversation.events) {
            return List.copyOf(conversation.events);
        }
    }

    /**
     * Records a text message once it is complete. A reply holding the bot's version is shortened to {@code {versionresult}},
     * since the version, commit and Java version change from build to build
     */
    @Override
    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
        this.partial.append(data);
        if (last) {
            String text = this.partial.toString();
            this.partial.setLength(0);
            this.events.add(text.contains("\"version-data\"") ? text.replaceAll("\"version-data\":\\{[^}]*\\}", "\"version-data\":{}")
                    .replaceAll("\"(version|java-version|os-version|commit|build-type)\":\"[^\"]*\"", "\"$1\":\"X\"") : text);
        }
        webSocket.request(1);
        return null;
    }

    /**
     * Records the close code sent by the bot
     */
    @Override
    public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
        this.events.add("[close " + statusCode + "]");
        this.ended.complete(null);
        return null;
    }

    /**
     * Records a dropped connection
     */
    @Override
    public void onError(WebSocket webSocket, Throwable error) {
        this.events.add("[error]");
        this.ended.complete(null);
    }
}
