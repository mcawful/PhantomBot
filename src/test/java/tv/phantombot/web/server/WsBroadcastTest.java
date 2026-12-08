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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpHeaders;

import io.netty.handler.codec.http.websocketx.WebSocketCloseStatus;
import tv.phantombot.web.panel.user.PanelUser;
import tv.phantombot.web.security.WsAuthenticationHandler;
import tv.phantombot.web.security.WsSharedRWTokenAuthenticationHandler;

/**
 * Checks which connections {@link WsSessionRegistry} sends a broadcast to, for every combination of sign-in, path, read-only state,
 * panel user and {@code includeReadOnly}
 *
 * @author mcawful
 */
class WsBroadcastTest {

    private static final String PATH = "/ws/alertspolls";

    private static Stream<Arguments> combinations() {
        List<Arguments> list = new ArrayList<>();
        for (Boolean authenticated : new Boolean[] { null, false, true }) {
            for (String uri : new String[] { PATH, "/ws/panel", null }) {
                for (Boolean readOnly : new Boolean[] { null, false, true }) {
                    for (boolean user : new boolean[] { false, true }) {
                        for (boolean includeReadOnly : new boolean[] { false, true }) {
                            boolean expected = Boolean.TRUE.equals(authenticated) && PATH.equals(uri)
                                    && (includeReadOnly || Boolean.FALSE.equals(readOnly) || user);
                            list.add(Arguments.of(authenticated, uri, readOnly, user, includeReadOnly, expected));
                        }
                    }
                }
            }
        }
        return list.stream();
    }

    private static WsSession session(Boolean authenticated, String uri, Boolean readOnly, boolean user) {
        WsSession ws = spy(new WsSession(null, uri, new HttpHeaders(), null));
        ws.setAttribute(WsAuthenticationHandler.ATTR_AUTHENTICATED, authenticated);
        ws.setAttribute(WsSharedRWTokenAuthenticationHandler.ATTR_IS_READ_ONLY, readOnly);
        if (user) {
            ws.setAttribute(WsSharedRWTokenAuthenticationHandler.ATTR_AUTH_USER, mock(PanelUser.class));
        }
        return ws;
    }

    /**
     * A broadcast reaches a connection only if it signed in on the path and, unless read-only connections are included, is known to be
     * read/write or has a panel user
     */
    @ParameterizedTest(name = "signed in {0}, path {1}, read-only {2}, user {3}, include read-only {4}: {5}")
    @MethodSource("combinations")
    void sendsOnlyToTheRightConnections(Boolean authenticated, String uri, Boolean readOnly, boolean user, boolean includeReadOnly, boolean expected) {
        WsSessionRegistry registry = new WsSessionRegistry();
        WsSession ws = session(authenticated, uri, readOnly, user);
        registry.add(ws);
        if (includeReadOnly) {
            registry.broadcast(PATH, "frame", true);
        } else {
            registry.broadcast(PATH, "frame");
        }
        if (expected) {
            verify(ws).send("frame");
        } else {
            verify(ws, never()).send("frame");
        }
    }

    /**
     * Only signed-in connections on the path are listed, a removed connection gets nothing, and closing all sends {@code 1001}
     */
    @Test
    void listsRemovesAndClosesConnections() {
        WsSessionRegistry registry = new WsSessionRegistry();
        WsSession signedIn = session(true, PATH, true, false);
        WsSession signedOut = session(false, PATH, false, false);
        WsSession otherPath = session(true, "/ws/panel", false, false);
        WsSession removed = session(true, PATH, false, false);
        registry.add(signedIn);
        registry.add(signedOut);
        registry.add(otherPath);
        registry.add(removed);
        registry.remove(removed);

        assertEquals(List.of(signedIn), registry.getSessions(PATH));

        registry.broadcast(PATH, "frame", true);
        verify(removed, never()).send("frame");

        registry.closeAll();
        verify(signedIn).close(WebSocketCloseStatus.ENDPOINT_UNAVAILABLE);
        verify(signedOut).close(WebSocketCloseStatus.ENDPOINT_UNAVAILABLE);
        verify(otherPath).close(WebSocketCloseStatus.ENDPOINT_UNAVAILABLE);
        verify(removed, never()).close(WebSocketCloseStatus.ENDPOINT_UNAVAILABLE);
    }
}
