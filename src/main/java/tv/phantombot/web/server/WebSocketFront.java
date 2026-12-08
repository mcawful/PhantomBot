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
import java.util.List;
import java.util.Optional;

import org.json.JSONStringer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.socket.WebSocketMessage;
import org.springframework.web.reactive.socket.WebSocketSession;
import org.springframework.web.reactive.socket.server.support.HandshakeWebSocketService;
import org.springframework.web.reactive.socket.server.upgrade.ReactorNettyRequestUpgradeStrategy;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;

import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.QueryStringDecoder;
import io.netty.handler.codec.http.websocketx.WebSocketCloseStatus;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import reactor.netty.http.server.WebsocketServerSpec;
import tv.phantombot.web.security.WsAuthenticationHandler;

/**
 * Upgrades requests to WebSockets, processes their frames and passes successful ones to the appropriate registered final handler
 * <p>
 * A connection is passed to its handler's handshake sign-in before its first frame, and its frames are handled one at a time, in order
 *
 * @author gmt2001
 * @author mcawful
 */
@Component
public final class WebSocketFront {

    /**
     * How large of websocket frames we expect (64KB)
     */
    private static final int MAX_WS_FRAME_SIZE = 64 * 1024;
    /**
     * Paths that may be used without TLS while TLS is on
     */
    private static final List<String> ALLOWNONSSLPATHS = List.of("/ws/alertspolls");
    /**
     * Performs the WebSocket handshake
     */
    private static final HandshakeWebSocketService HANDSHAKE_SERVICE = new HandshakeWebSocketService(
            new ReactorNettyRequestUpgradeStrategy(() -> WebsocketServerSpec.builder().maxFramePayloadLength(MAX_WS_FRAME_SIZE)
                    .compress(true).maxDecompressionBufferSize(4 * MAX_WS_FRAME_SIZE)));

    private final WebHandlerRegistry registry;
    private final WsSessionRegistry sessions;
    private final ObjectProvider<HTTPWSServer> serverProvider;

    /**
     * Constructor
     *
     * @param registry The registered handlers
     * @param sessions The open connections, which a connection is added to once it has passed the handshake
     * @param serverProvider Provides the {@link HTTPWSServer}, which says whether TLS is on
     */
    WebSocketFront(WebHandlerRegistry registry, WsSessionRegistry sessions, ObjectProvider<HTTPWSServer> serverProvider) {
        this.registry = registry;
        this.sessions = sessions;
        this.serverProvider = serverProvider;
    }

    /**
     * Upgrades a request to a WebSocket. The upgrade always succeeds; an unknown path, or a plain connection while TLS is on, is answered
     * with an error frame and a close frame afterwards
     *
     * @param exchange The request
     * @return A {@link Mono} that completes when the connection has ended
     */
    public Mono<Void> handle(ServerWebExchange exchange) {
        ServerHttpRequest request = exchange.getRequest();
        String requestUri = HttpServerPageHandler.rawUri(exchange);
        HttpHeaders headers = request.getHeaders();
        InetSocketAddress remoteAddress = request.getRemoteAddress();
        boolean refuseNonSsl = !HTTPWSServer.isSecureConnection(request) && this.serverProvider.getObject().isTlsEnabled()
                && !isNonSslAllowed(headers, requestUri);

        return HANDSHAKE_SERVICE.handleRequest(exchange, session -> this.handleSession(session, requestUri, headers, remoteAddress, refuseNonSsl))
                .onErrorMap(ResponseStatusException.class, ex -> new PbHttpException(HttpResponseStatus.valueOf(ex.getStatusCode().value())));
    }

    /**
     * Indicates if a connection may be used without TLS while TLS is on
     *
     * @param headers The headers of the handshake request
     * @param requestUri The raw URI of the handshake request
     * @return {@code true} if allowed
     */
    private static boolean isNonSslAllowed(HttpHeaders headers, String requestUri) {
        if (headers.getFirst(HTTPWSServer.HEADER_X_FORWARDED_HOST) != null || headers.getFirst(HTTPWSServer.HEADER_CF_RAY) != null) {
            return true;
        }

        String path = new QueryStringDecoder(requestUri).path();
        for (String u : ALLOWNONSSLPATHS) {
            if (path.startsWith(u)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Runs an upgraded connection
     *
     * @param session The Spring session
     * @param requestUri The raw URI of the handshake request
     * @param headers The headers of the handshake request
     * @param remoteAddress The address of the client
     * @param refuseNonSsl Whether the connection is refused because it does not use TLS
     * @return A {@link Mono} that completes when the connection has ended
     */
    private Mono<Void> handleSession(WebSocketSession session, String requestUri, HttpHeaders headers, InetSocketAddress remoteAddress,
            boolean refuseNonSsl) {
        String ruri = this.registry.resolveWsPath(requestUri);
        WsFrameHandler h = ruri.isBlank() ? null : this.registry.getWsHandler(ruri);
        WsSession ws = new WsSession(session, h == null ? null : ruri, headers, remoteAddress);
        Mono<Void> output = ws.writeOutbound();
        Mono<Void> input;

        if (refuseNonSsl || h == null) {
            JSONStringer jsonObject = new JSONStringer();
            if (refuseNonSsl) {
                jsonObject.object().key("errors").array().object()
                        .key("status").value("426")
                        .key("title").value("Upgrade Required")
                        .key("detail").value("WSS Required")
                        .endObject().endArray().endObject();
            } else {
                jsonObject.object().key("errors").array().object()
                        .key("status").value("404")
                        .key("title").value("URI Path Not Found")
                        .key("detail").value("The URI path '" + requestUri + "' does not have a valid handler")
                        .endObject().endArray().endObject();

                tv.phantombot.console.debug.println("404 WS: " + requestUri);
            }

            ws.send(jsonObject.toString());
            ws.close(WebSocketCloseStatus.POLICY_VIOLATION);
            input = session.receive().then();
        } else {
            tv.phantombot.console.debug.println("200 WS: " + requestUri + "   Remote: [" + remoteAddress + "]");
            input = Mono.fromRunnable(() -> this.connect(ws, h)).subscribeOn(Schedulers.boundedElastic())
                    .thenMany(session.receive()
                            .filter(m -> m.getType() == WebSocketMessage.Type.TEXT || m.getType() == WebSocketMessage.Type.BINARY)
                            .map(m -> m.getType() == WebSocketMessage.Type.TEXT ? Optional.of(m.getPayloadAsText()) : Optional.<String>empty()))
                    .concatMap(text -> Mono.fromRunnable(() -> processFrame(ws, h, text.orElse(null))).subscribeOn(Schedulers.boundedElastic()))
                    .then();
        }

        return Mono.when(input.onErrorResume(ex -> {
            tv.phantombot.console.debug.printOrLogStackTrace(ex);
            ws.close(WebSocketCloseStatus.INTERNAL_SERVER_ERROR);
            return Mono.empty();
        }).doFinally(s -> ws.endOutbound()), output)
                .doFinally(s -> Schedulers.boundedElastic().schedule(() -> this.closed(ws, h)));
    }

    /**
     * Runs the handshake authentication of a new connection and adds it to the open connections
     *
     * @param ws The connection
     * @param h The handler of the connection
     */
    private void connect(WsSession ws, WsFrameHandler h) {
        synchronized (ws.frameLock) {
            if (ws.closed) {
                return;
            }

            try {
                h.getAuthHandler().checkAuthorizationHeaders(ws);
                ws.setAttributeIfAbsent(WsAuthenticationHandler.ATTR_AUTHENTICATED, Boolean.FALSE);
                this.sessions.add(ws);
            } catch (Exception ex) {
                tv.phantombot.console.debug.printOrLogStackTrace(ex);
                ws.close(WebSocketCloseStatus.INTERNAL_SERVER_ERROR);
            }
        }
    }

    /**
     * Checks the authorization of a frame and passes it to the handler
     *
     * @param ws The connection
     * @param h The handler of the connection
     * @param text The text of the frame; {@code null} for a binary frame
     */
    private static void processFrame(WsSession ws, WsFrameHandler h, String text) {
        synchronized (ws.frameLock) {
            if (ws.closed || ws.isClosing()) {
                return;
            }

            try {
                if (h.getAuthHandler().checkAuthorization(ws, text)) {
                    h.handleFrame(ws, text);
                }
            } catch (Exception ex) {
                tv.phantombot.console.debug.printOrLogStackTrace(ex);
                ws.close(WebSocketCloseStatus.INTERNAL_SERVER_ERROR);
            }
        }
    }

    /**
     * Removes a closed connection from the open connections and informs its handler, once
     *
     * @param ws The connection
     * @param h The handler of the connection; {@code null} if none
     */
    private void closed(WsSession ws, WsFrameHandler h) {
        ws.endOutbound();
        synchronized (ws.frameLock) {
            if (ws.closed) {
                return;
            }

            ws.closed = true;
            this.sessions.remove(ws);

            if (h != null) {
                try {
                    h.onClose(ws);
                } catch (Exception ex) {
                    tv.phantombot.console.err.printStackTrace(ex);
                }
            }
        }
    }
}
