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

import java.net.InetSocketAddress;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.http.HttpHeaders;
import org.springframework.web.reactive.socket.CloseStatus;
import org.springframework.web.reactive.socket.WebSocketSession;

import io.netty.handler.codec.http.websocketx.WebSocketCloseStatus;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;

/**
 * A connection to one of the WebSocket endpoints of the server
 * <p>
 * Frames sent with {@link #send(String)} go out in the order of the calls, from any thread. {@link #close(int, String)} sends the
 * close frame after every frame queued before it. A connection whose client does not keep up is closed once more than
 * {@link #MAX_QUEUED_CHARACTERS} characters wait to be sent; a single frame is always accepted when nothing else waits
 *
 * @author mcawful
 */
public final class WsSession {

    /**
     * The underlying Spring session
     */
    private final WebSocketSession session;
    /**
     * The matched handler key, or {@code null} if no handler matched
     */
    private final String uri;
    /**
     * The headers of the handshake request
     */
    private final HttpHeaders handshakeHeaders;
    /**
     * The address of the client
     */
    private final InetSocketAddress remoteAddress;
    /**
     * The attributes of the connection
     */
    private final Map<String, Object> attributes = new ConcurrentHashMap<>();
    /**
     * The queue of frames to send; a {@link CloseStatus} ends it
     */
    private final Sinks.Many<Object> outbound = Sinks.many().unicast().onBackpressureBuffer();
    /**
     * The most characters that may wait to be sent (16 Mi); a frame that would go over it is dropped and the connection is closed, unless
     * nothing else waits
     */
    static final long MAX_QUEUED_CHARACTERS = 16L * 1024 * 1024;
    /**
     * The characters of the frames that wait to be sent
     */
    private final AtomicLong queuedCharacters = new AtomicLong();
    /**
     * Ends the outbound queue at once, dropping the frames that wait in it, when the client did not keep up
     */
    private final Sinks.Empty<Void> overflow = Sinks.empty();
    /**
     * Whether the connection was closed because the client did not keep up
     */
    private boolean overflowed = false;
    /**
     * The close status requested with {@link #close(int, String)}, if any
     */
    private CloseStatus closeStatus = null;
    /**
     * Whether the outbound queue has ended
     */
    private boolean outboundDone = false;
    /**
     * Held while a frame is processed, and while the close callback runs, so they never overlap
     */
    final Object frameLock = new Object();
    /**
     * Whether the close callback has run. Guarded by {@link #frameLock}
     */
    boolean closed = false;

    /**
     * Constructor
     *
     * @param session The underlying Spring session
     * @param uri The matched handler key, or {@code null} if no handler matched
     * @param handshakeHeaders The headers of the handshake request
     * @param remoteAddress The address of the client
     */
    WsSession(WebSocketSession session, String uri, HttpHeaders handshakeHeaders, InetSocketAddress remoteAddress) {
        this.session = session;
        this.uri = uri;
        this.handshakeHeaders = handshakeHeaders;
        this.remoteAddress = remoteAddress;
    }

    /**
     * Gets the handler key the connection was matched to
     *
     * @return The registered path of the handler
     */
    public String getUri() {
        return this.uri;
    }

    /**
     * Gets the headers of the handshake request
     *
     * @return The headers
     */
    public HttpHeaders getHandshakeHeaders() {
        return this.handshakeHeaders;
    }

    /**
     * Gets the address of the client
     *
     * @return The address; {@code null} if not known
     */
    public InetSocketAddress getRemoteAddress() {
        return this.remoteAddress;
    }

    /**
     * Gets the attributes of the connection. The map is thread-safe and does not accept {@code null} keys or values
     *
     * @return The attributes
     */
    public Map<String, Object> getAttributes() {
        return this.attributes;
    }

    /**
     * Gets an attribute of the connection
     *
     * @param <T> The type of the value
     * @param name The name of the attribute
     * @return The value; {@code null} if not set
     */
    @SuppressWarnings("unchecked")
    public <T> T getAttribute(String name) {
        return (T) this.attributes.get(name);
    }

    /**
     * Sets an attribute of the connection
     *
     * @param name The name of the attribute
     * @param value The value; {@code null} removes the attribute
     */
    public void setAttribute(String name, Object value) {
        if (value == null) {
            this.attributes.remove(name);
        } else {
            this.attributes.put(name, value);
        }
    }

    /**
     * Sets an attribute of the connection, if it is not set yet
     *
     * @param <T> The type of the value
     * @param name The name of the attribute
     * @param value The value; {@code null} changes nothing
     * @return The value that was already set; {@code null} if the attribute was not set
     */
    @SuppressWarnings("unchecked")
    public <T> T setAttributeIfAbsent(String name, T value) {
        if (value == null) {
            return (T) this.attributes.get(name);
        }

        return (T) this.attributes.putIfAbsent(name, value);
    }

    /**
     * Sends a text frame. Callable from any thread; frames go out in the order of the calls. Does nothing once the connection is closing
     * <p>
     * If other frames wait and the frame would make more than {@link #MAX_QUEUED_CHARACTERS} characters wait to be sent, it is dropped
     * with the frames that wait, and the connection is closed with {@code 1008 Policy violation} at once. A frame is always accepted
     * when nothing else waits, so a single large reply reaches a client that keeps up
     *
     * @param text The text to send
     */
    public void send(String text) {
        synchronized (this.outbound) {
            if (this.outboundDone || text == null) {
                return;
            }

            long queued = this.queuedCharacters.get();
            if (queued == 0 || queued + text.length() <= MAX_QUEUED_CHARACTERS) {
                this.queuedCharacters.addAndGet(text.length());
                this.outbound.tryEmitNext(text);
                return;
            }

            this.closeStatus = new CloseStatus(WebSocketCloseStatus.POLICY_VIOLATION.code(), WebSocketCloseStatus.POLICY_VIOLATION.reasonText());
            this.outboundDone = true;
            this.overflowed = true;
        }

        tv.phantombot.console.warn.println("Closed WS client [" + this.remoteAddress + "] Uri: " + this.uri + ": more than " + MAX_QUEUED_CHARACTERS
                + " characters were waiting to be sent");
        this.overflow.tryEmitEmpty();
        this.session.close(this.closeStatus).onErrorResume(ex -> {
            tv.phantombot.console.debug.printOrLogStackTrace(ex);
            return Mono.empty();
        }).subscribe();
    }

    /**
     * Sends a close frame, after every frame queued before it, and then closes the connection. Does nothing once the connection is closing
     *
     * @param code The close code
     * @param reason The close reason
     */
    public void close(int code, String reason) {
        synchronized (this.outbound) {
            if (this.outboundDone) {
                return;
            }

            this.closeStatus = new CloseStatus(code, reason);
            this.outbound.tryEmitNext(this.closeStatus);
            this.outboundDone = true;
        }
    }

    /**
     * Sends a close frame, after every frame queued before it, and then closes the connection. Does nothing once the connection is closing
     *
     * @param status The close status
     */
    public void close(WebSocketCloseStatus status) {
        this.close(status.code(), status.reasonText());
    }

    /**
     * Indicates if a close frame was requested with {@link #close(int, String)}
     *
     * @return {@code true} if the connection is closing
     */
    boolean isClosing() {
        synchronized (this.outbound) {
            return this.closeStatus != null;
        }
    }

    /**
     * Ends the outbound queue without a close frame, once the connection has closed
     */
    void endOutbound() {
        synchronized (this.outbound) {
            if (!this.outboundDone) {
                this.outboundDone = true;
                this.outbound.tryEmitComplete();
            }
        }
    }

    /**
     * Writes the outbound queue to the connection, then the close frame if one was requested
     *
     * @return A {@link Mono} that completes when the queue has ended
     */
    Mono<Void> writeOutbound() {
        Flux<Object> queue = this.outbound.asFlux().takeWhile(item -> item instanceof String).takeUntilOther(this.overflow.asMono());

        return this.session.send(queue.map(item -> {
            this.queuedCharacters.addAndGet(-((String) item).length());
            return this.session.textMessage((String) item);
        }))
                .onErrorResume(ex -> {
                    tv.phantombot.console.debug.printOrLogStackTrace(ex);
                    return Mono.empty();
                })
                .then(Mono.defer(() -> {
                    CloseStatus status;
                    synchronized (this.outbound) {
                        // A connection closed by send(String) already has its close frame
                        status = this.overflowed ? null : this.closeStatus;
                    }

                    return status == null || !this.session.isOpen() ? Mono.<Void>empty() : this.session.close(status);
                }))
                .onErrorResume(ex -> {
                    tv.phantombot.console.debug.printOrLogStackTrace(ex);
                    return Mono.empty();
                });
    }
}
