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
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.json.JSONObject;

/**
 * A connection to a throwaway bot's panel socket, signed in with a token, that sends requests and waits for their replies
 *
 * @author mcawful
 */
final class PanelSocket implements WebSocket.Listener, AutoCloseable {

    private final BlockingQueue<JSONObject> messages = new LinkedBlockingQueue<>();
    private final StringBuilder partial = new StringBuilder();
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
        PanelSocket panel = new PanelSocket();
        try {
            panel.socket = bot.client().newWebSocketBuilder().buildAsync(bot.wsUri("/ws/panel"), panel).get(10, TimeUnit.SECONDS);
        } catch (ExecutionException | TimeoutException ex) {
            throw new IOException("Can not open /ws/panel", ex);
        }
        JSONObject answer = panel.send(new JSONObject().put("authenticate", token), Duration.ofSeconds(10));
        if (answer == null || !answer.has("authresult")) {
            panel.close();
            throw new IOException("The sign-in was not answered: " + answer);
        }
        if (!"true".equals(answer.getString("authresult"))) {
            panel.close();
            throw new IOException("The sign-in was refused: " + answer);
        }
        return panel;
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
     * Closes the connection
     */
    @Override
    public void close() {
        if (this.socket != null) {
            this.socket.abort();
        }
    }
}
