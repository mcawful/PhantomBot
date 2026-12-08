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

import tv.phantombot.web.security.WsAuthenticationHandler;

import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.QueryStringDecoder;
import io.netty.handler.codec.http.websocketx.WebSocketCloseStatus;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Optional;
import org.json.JSONStringer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.web.reactive.socket.WebSocketMessage;
import org.springframework.web.reactive.socket.WebSocketSession;
import org.springframework.web.reactive.socket.server.support.HandshakeWebSocketService;
import org.springframework.web.reactive.socket.server.upgrade.ReactorNettyRequestUpgradeStrategy;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import reactor.netty.http.server.WebsocketServerSpec;
import tv.phantombot.app.PhantomBotApplication;

/**
 * Upgrades requests to WebSockets, processes their frames and passes successful ones to the appropriate registered final handler
 *
 * @author gmt2001
 */
public final class WebSocketFrameHandler {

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

    /**
     * Static class
     */
    private WebSocketFrameHandler() {
    }

    /**
     * Upgrades a request to a WebSocket. The upgrade always succeeds; an unknown path, or a plain connection while TLS is on, is answered
     * with an error frame and a close frame afterwards
     *
     * @param exchange The request
     * @param registry The registered handlers
     * @param sessions The open connections, which a connection is added to once it has passed the handshake
     * @return A {@link Mono} that completes when the connection has ended
     */
    public static Mono<Void> handleUpgrade(ServerWebExchange exchange, WebHandlerRegistry registry, WsSessionRegistry sessions) {
        ServerHttpRequest request = exchange.getRequest();
        String requestUri = HttpServerPageHandler.rawUri(exchange);
        HttpHeaders headers = request.getHeaders();
        InetSocketAddress remoteAddress = request.getRemoteAddress();
        boolean secure = HTTPWSServer.isSecureConnection(request);
        boolean refuseNonSsl = !secure && PhantomBotApplication.getBean(HTTPWSServer.class).isTlsEnabled() && !isNonSslAllowed(headers, requestUri);

        return HANDSHAKE_SERVICE.handleRequest(exchange, session -> handleSession(session, registry, sessions, requestUri, headers, remoteAddress, secure,
                refuseNonSsl))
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
     * @param registry The registered handlers
     * @param sessions The open connections
     * @param requestUri The raw URI of the handshake request
     * @param headers The headers of the handshake request
     * @param remoteAddress The address of the client
     * @param secure Whether the connection uses TLS
     * @param refuseNonSsl Whether the connection is refused because it does not use TLS
     * @return A {@link Mono} that completes when the connection has ended
     */
    private static Mono<Void> handleSession(WebSocketSession session, WebHandlerRegistry registry, WsSessionRegistry sessions, String requestUri,
            HttpHeaders headers, InetSocketAddress remoteAddress, boolean secure, boolean refuseNonSsl) {
        String ruri = registry.resolveWsPath(requestUri);
        WsFrameHandler h = ruri.isBlank() ? null : registry.getWsHandler(ruri);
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
            input = Mono.fromRunnable(() -> connect(ws, h, sessions)).subscribeOn(Schedulers.boundedElastic())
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
                .doFinally(s -> Schedulers.boundedElastic().schedule(() -> closed(ws, h, sessions)));
    }

    /**
     * Runs the handshake authentication of a new connection and adds it to the list of sessions
     *
     * @param ws The connection
     * @param h The handler of the connection
     * @param sessions The open connections
     */
    private static void connect(WsSession ws, WsFrameHandler h, WsSessionRegistry sessions) {
        synchronized (ws.frameLock) {
            if (ws.closed) {
                return;
            }

            try {
                h.getAuthHandler().checkAuthorizationHeaders(ws);
                ws.setAttributeIfAbsent(WsAuthenticationHandler.ATTR_AUTHENTICATED, Boolean.FALSE);
                sessions.add(ws);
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
     * Removes a closed connection from the list of sessions and informs its handler, once
     *
     * @param ws The connection
     * @param h The handler of the connection; {@code null} if none
     * @param sessions The open connections
     */
    private static void closed(WsSession ws, WsFrameHandler h, WsSessionRegistry sessions) {
        ws.endOutbound();
        synchronized (ws.frameLock) {
            if (ws.closed) {
                return;
            }

            ws.closed = true;
            sessions.remove(ws);

            if (h != null) {
                try {
                    h.onClose(ws);
                } catch (Exception ex) {
                    tv.phantombot.console.err.printStackTrace(ex);
                }
            }
        }
    }

    /**
     * Transmits a text frame to all authenticated clients that are connected to a specific URI and are not read-only
     *
     * @param uri The URI to filter clients by for the broadcast
     * @param text The text to transmit
     * @deprecated Inject {@link WsSessionRegistry} and use {@link WsSessionRegistry#broadcast(String, String)}; this method is kept for
     * addons
     */
    @Deprecated(since = "3.24.2.0", forRemoval = true)
    public static void broadcastWsFrame(String uri, String text) {
        PhantomBotApplication.getBean(WsSessionRegistry.class).broadcast(uri, text);
    }

    /**
     * Transmits a text frame to all authenticated clients that are connected to a specific URI
     * <p>
     * Unless {@code includeReadOnly} is {@code true}, read-only clients without a panel user are skipped. A client whose read-only state is not
     * known yet counts as read-only
     *
     * @param uri The URI to filter clients by for the broadcast
     * @param text The text to transmit
     * @param includeReadOnly Whether to include read-only clients
     * @deprecated Inject {@link WsSessionRegistry} and use {@link WsSessionRegistry#broadcast(String, String, boolean)}; this method is kept
     * for addons
     */
    @Deprecated(since = "3.24.2.0", forRemoval = true)
    public static void broadcastWsFrame(String uri, String text, boolean includeReadOnly) {
        PhantomBotApplication.getBean(WsSessionRegistry.class).broadcast(uri, text, includeReadOnly);
    }

    /**
     * Sends a close frame with {@code 1001 Endpoint unavailable} to all connections and closes them
     *
     * @deprecated Inject {@link WsSessionRegistry} and use {@link WsSessionRegistry#closeAll()}; this method is kept for addons
     */
    @Deprecated(since = "3.24.2.0", forRemoval = true)
    public static void closeAllWsSessions() {
        PhantomBotApplication.getBean(WsSessionRegistry.class).closeAll();
    }

    /**
     * Gets the authenticated connections to a specific URI
     *
     * @param uri The URI to filter clients by
     * @return A copy of the list of connections
     * @deprecated Inject {@link WsSessionRegistry} and use {@link WsSessionRegistry#getSessions(String)}; this method is kept for addons
     */
    @Deprecated(since = "3.24.2.0", forRemoval = true)
    public static List<WsSession> getWsSessions(String uri) {
        return PhantomBotApplication.getBean(WsSessionRegistry.class).getSessions(uri);
    }

    /**
     * Registers a WS URI path to a {@link WsFrameHandler}
     *
     * @param path The URI path to bind the handler to
     * @param handler The {@link WsFrameHandler} that will handle the requests
     * @throws IllegalArgumentException If {@code path} is either already registered, or illegal
     * @see HTTPWSServer#validateUriPath(String, boolean)
     * @deprecated Inject {@link WebHandlerRegistry} and use {@link WebHandlerRegistry#registerWsHandler(String, WsFrameHandler)}; this method
     * is kept for addons
     */
    @Deprecated(since = "3.24.2.0", forRemoval = true)
    public static void registerWsHandler(String path, WsFrameHandler handler) {
        PhantomBotApplication.getBean(WebHandlerRegistry.class).registerWsHandler(path, handler);
    }

    /**
     * Deregisters a WS URI path
     *
     * @param path The path to deregister
     * @deprecated Inject {@link WebHandlerRegistry} and use {@link WebHandlerRegistry#deregisterWsHandler(String)}; this method is kept for
     * addons
     */
    @Deprecated(since = "3.24.2.0", forRemoval = true)
    public static void deregisterWsHandler(String path) {
        PhantomBotApplication.getBean(WebHandlerRegistry.class).deregisterWsHandler(path);
    }
}
