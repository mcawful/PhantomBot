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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.Test;
import org.reactivestreams.Publisher;
import org.reactivestreams.Subscription;
import org.springframework.http.HttpHeaders;
import org.springframework.web.reactive.socket.CloseStatus;
import org.springframework.web.reactive.socket.WebSocketMessage;
import org.springframework.web.reactive.socket.WebSocketSession;

import reactor.core.publisher.BaseSubscriber;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Checks that a connection whose client does not read is closed once too much waits to be sent, and that frames the client has read
 * no longer count
 *
 * @author mcawful
 */
class WsSessionTest {

    private static final String MEBI = "x".repeat(1024 * 1024);
    private static final CloseStatus POLICY_VIOLATION = new CloseStatus(1008, "Policy violation");

    private final List<String> written = new CopyOnWriteArrayList<>();
    private final WebSocketSession spring = mock(WebSocketSession.class);
    private BaseSubscriber<WebSocketMessage> client;

    /**
     * Opens a connection whose client reads the specified number of frames
     *
     * @param reads how many frames the client reads before it stops
     * @return the connection, with its outbound queue running
     */
    private WsSession open(long reads) {
        when(this.spring.textMessage(anyString())).thenAnswer(inv -> {
            this.written.add(inv.getArgument(0));
            return mock(WebSocketMessage.class);
        });
        when(this.spring.send(any())).thenAnswer(inv -> Mono.<Void>create(sink -> {
            Publisher<WebSocketMessage> frames = inv.getArgument(0);
            this.client = new BaseSubscriber<>() {
                @Override
                protected void hookOnSubscribe(Subscription subscription) {
                    if (reads > 0) {
                        subscription.request(reads);
                    }
                }

                @Override
                protected void hookOnComplete() {
                    sink.success();
                }
            };
            Flux.from(frames).subscribe(this.client);
        }));
        when(this.spring.close(any())).thenReturn(Mono.empty());
        when(this.spring.isOpen()).thenReturn(true);

        WsSession ws = new WsSession(this.spring, "/ws/panel", new HttpHeaders(), null);
        ws.writeOutbound().subscribe();
        return ws;
    }

    /**
     * Up to the limit waits without closing; one more character closes the connection with {@code 1008} at once, the frames that wait are
     * dropped, and later frames are not queued
     */
    @Test
    void closesAClientThatDoesNotRead() {
        WsSession ws = this.open(0);
        for (int i = 0; i < 16; i++) {
            ws.send(MEBI);
        }
        verify(this.spring, never()).close(any());

        ws.send("x");
        verify(this.spring).close(POLICY_VIOLATION);
        assertTrue(ws.isClosing());

        ws.send("later");
        this.client.request(Long.MAX_VALUE);
        assertEquals(List.of(), this.written);
    }

    /**
     * Frames the client has read no longer count against the limit
     */
    @Test
    void keepsAClientThatReads() {
        WsSession ws = this.open(Long.MAX_VALUE);
        for (int i = 0; i < 40; i++) {
            ws.send(MEBI);
        }
        verify(this.spring, never()).close(any());
        assertEquals(40, this.written.size());
    }

    /**
     * Room freed by frames the client reads can be used again
     */
    @Test
    void countsOnlyWhatWaits() {
        WsSession ws = this.open(0);
        for (int i = 0; i < 16; i++) {
            ws.send(MEBI);
        }
        this.client.request(1);
        assertEquals(1, this.written.size());

        ws.send(MEBI);
        verify(this.spring, never()).close(any());
        ws.send("x");
        verify(this.spring).close(POLICY_VIOLATION);
    }

    /**
     * A single frame over the limit is sent when nothing else waits, also to a client that has not read it yet; a frame sent while it
     * still waits closes the connection
     */
    @Test
    void acceptsOneLargeFrameWhenNothingWaits() {
        WsSession ws = this.open(0);
        ws.send(MEBI.repeat(17));
        verify(this.spring, never()).close(any());

        ws.send("x");
        verify(this.spring).close(POLICY_VIOLATION);
    }

    /**
     * A single frame over the limit reaches a client that reads
     */
    @Test
    void sendsOneLargeFrameToAClientThatReads() {
        WsSession ws = this.open(Long.MAX_VALUE);
        ws.send(MEBI.repeat(17));
        ws.send("x");
        verify(this.spring, never()).close(any());
        assertEquals(2, this.written.size());
    }
}
