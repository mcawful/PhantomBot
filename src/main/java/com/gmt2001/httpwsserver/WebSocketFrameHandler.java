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
package com.gmt2001.httpwsserver;

import com.gmt2001.httpwsserver.auth.WsAuthenticationHandler;
import com.gmt2001.httpwsserver.auth.WsSharedRWTokenAuthenticationHandler;

import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.QueryStringDecoder;
import io.netty.handler.codec.http.websocketx.WebSocketCloseStatus;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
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
import tv.phantombot.PhantomBotApplication;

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
     * A map of registered {@link WsFrameHandler} for handling WebSockets
     */
    static Map<String, WsFrameHandler> wsFrameHandlers = new ConcurrentHashMap<>();
    /**
     * Represents a {@link Queue} containing all current WS Sessions
     */
    private static final Queue<WsSession> WS_SESSIONS = new ConcurrentLinkedQueue<>();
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
     * @return A {@link Mono} that completes when the connection has ended
     */
    public static Mono<Void> handleUpgrade(ServerWebExchange exchange) {
        ServerHttpRequest request = exchange.getRequest();
        String requestUri = HttpServerPageHandler.rawUri(exchange);
        HttpHeaders headers = request.getHeaders();
        InetSocketAddress remoteAddress = request.getRemoteAddress();
        boolean secure = HTTPWSServer.isSecureConnection(request);
        boolean refuseNonSsl = !secure && PhantomBotApplication.getBean(HTTPWSServer.class).isTlsEnabled() && !isNonSslAllowed(headers, requestUri);

        return HANDSHAKE_SERVICE.handleRequest(exchange, session -> handleSession(session, requestUri, headers, remoteAddress, secure, refuseNonSsl))
                .onErrorResume(ResponseStatusException.class, ex -> exchange.getResponse().isCommitted() ? Mono.<Void>empty()
                        : HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.valueOf(ex.getStatusCode().value())));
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
     * @param secure Whether the connection uses TLS
     * @param refuseNonSsl Whether the connection is refused because it does not use TLS
     * @return A {@link Mono} that completes when the connection has ended
     */
    private static Mono<Void> handleSession(WebSocketSession session, String requestUri, HttpHeaders headers, InetSocketAddress remoteAddress,
            boolean secure, boolean refuseNonSsl) {
        String ruri = determineWsFrameHandler(requestUri);
        WsFrameHandler h = ruri.isBlank() ? null : wsFrameHandlers.get(ruri);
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

                com.gmt2001.Console.debug.println("404 WS: " + requestUri);
            }

            ws.send(jsonObject.toString());
            ws.close(WebSocketCloseStatus.POLICY_VIOLATION);
            input = session.receive().then();
        } else {
            com.gmt2001.Console.debug.println("200 WS: " + requestUri + "   Remote: [" + remoteAddress + "]");
            input = Mono.fromRunnable(() -> connect(ws, h)).subscribeOn(Schedulers.boundedElastic())
                    .thenMany(session.receive()
                            .filter(m -> m.getType() == WebSocketMessage.Type.TEXT || m.getType() == WebSocketMessage.Type.BINARY)
                            .map(m -> m.getType() == WebSocketMessage.Type.TEXT ? Optional.of(m.getPayloadAsText()) : Optional.<String>empty()))
                    .concatMap(text -> Mono.fromRunnable(() -> processFrame(ws, h, text.orElse(null))).subscribeOn(Schedulers.boundedElastic()))
                    .then();
        }

        return Mono.when(input.onErrorResume(ex -> {
            com.gmt2001.Console.debug.printOrLogStackTrace(ex);
            ws.close(WebSocketCloseStatus.INTERNAL_SERVER_ERROR);
            return Mono.empty();
        }).doFinally(s -> ws.endOutbound()), output)
                .doFinally(s -> Schedulers.boundedElastic().schedule(() -> closed(ws, h)));
    }

    /**
     * Runs the handshake authentication of a new connection and adds it to the list of sessions
     *
     * @param ws The connection
     * @param h The handler of the connection
     */
    private static void connect(WsSession ws, WsFrameHandler h) {
        synchronized (ws.frameLock) {
            if (ws.closed) {
                return;
            }

            try {
                h.getAuthHandler().checkAuthorizationHeaders(ws);
                ws.setAttributeIfAbsent(WsAuthenticationHandler.ATTR_AUTHENTICATED, Boolean.FALSE);
                WS_SESSIONS.add(ws);
            } catch (Exception ex) {
                com.gmt2001.Console.debug.printOrLogStackTrace(ex);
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
                com.gmt2001.Console.debug.printOrLogStackTrace(ex);
                ws.close(WebSocketCloseStatus.INTERNAL_SERVER_ERROR);
            }
        }
    }

    /**
     * Removes a closed connection from the list of sessions and informs its handler, once
     *
     * @param ws The connection
     * @param h The handler of the connection; {@code null} if none
     */
    private static void closed(WsSession ws, WsFrameHandler h) {
        ws.endOutbound();
        synchronized (ws.frameLock) {
            if (ws.closed) {
                return;
            }

            ws.closed = true;
            WS_SESSIONS.remove(ws);

            if (h != null) {
                try {
                    h.onClose(ws);
                } catch (Exception ex) {
                    com.gmt2001.Console.err.printStackTrace(ex);
                }
            }
        }
    }

    /**
     * Determines the best {@link WsFrameHandler} to use for a given URI
     *
     * @param uri The URI to check
     * @return The key of the {@link WsFrameHandler} to use, or {@code ""} if none were found
     */
    static String determineWsFrameHandler(String uri) {
        String bestMatch = "";

        if (uri.contains("..")) {
            return bestMatch;
        }

        for (String k : wsFrameHandlers.keySet()) {
            if (uri.startsWith(k) && k.length() > bestMatch.length()) {
                bestMatch = k;
            }
        }

        return bestMatch;
    }

    /**
     * Transmits a text frame to all authenticated clients that are connected to a specific URI and are not read-only
     *
     * @param uri The URI to filter clients by for the broadcast
     * @param text The text to transmit
     */
    public static void broadcastWsFrame(String uri, String text) {
        broadcastWsFrame(uri, text, false);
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
     */
    public static void broadcastWsFrame(String uri, String text, boolean includeReadOnly) {
        com.gmt2001.Console.debug.println("Broadcasting frame to Uri [" + uri + "]");
        WS_SESSIONS.forEach((ws) -> {
            boolean authenticated = Boolean.TRUE.equals(ws.getAttribute(WsAuthenticationHandler.ATTR_AUTHENTICATED));
            boolean uriMatch = uri.equals(ws.getUri());
            if (authenticated && uriMatch) {
                if (!includeReadOnly && !Boolean.FALSE.equals(ws.getAttribute(WsSharedRWTokenAuthenticationHandler.ATTR_IS_READ_ONLY))
                        && ws.getAttribute(WsSharedRWTokenAuthenticationHandler.ATTR_AUTH_USER) == null) {
                    com.gmt2001.Console.debug.println("Did not broadcast to client [" + ws.getRemoteAddress() + "] Authenticated: t   Uri: " + ws.getUri()
                            + "   Uri match: t   Read-only: t");
                    return;
                }
                com.gmt2001.Console.debug.println("Broadcast to client [" + ws.getRemoteAddress() + "]");
                ws.send(text);
            } else {
                com.gmt2001.Console.debug.println("Did not broadcast to client [" + ws.getRemoteAddress() + "] Authenticated: " + (authenticated ? "t" : "f")
                        + "   Uri: " + ws.getUri() + "   Uri match: " + (uriMatch ? "t" : "f"));
            }
        });
    }

    /**
     * Sends a close frame with {@code 1001 Endpoint unavailable} to all connections and closes them
     */
    public static void closeAllWsSessions() {
        WS_SESSIONS.forEach((ws) -> ws.close(WebSocketCloseStatus.ENDPOINT_UNAVAILABLE));
    }

    /**
     * Gets the authenticated connections to a specific URI
     *
     * @param uri The URI to filter clients by
     * @return A copy of the list of connections
     */
    public static List<WsSession> getWsSessions(String uri) {
        List<WsSession> sessions = new ArrayList<>();

        WS_SESSIONS.forEach((ws) -> {
            if (Boolean.TRUE.equals(ws.getAttribute(WsAuthenticationHandler.ATTR_AUTHENTICATED)) && uri.equals(ws.getUri())) {
                sessions.add(ws);
            }
        });

        return sessions;
    }

    /**
     * Registers a WS URI path to a {@link WsFrameHandler}
     *
     * @param path The URI path to bind the handler to
     * @param handler The {@link WsFrameHandler} that will handle the requests
     * @throws IllegalArgumentException If {@code path} is either already registered, or illegal
     * @see HTTPWSServer#validateUriPath(String, boolean)
     */
    public static void registerWsHandler(String path, WsFrameHandler handler) {
        if (HTTPWSServer.validateUriPath(path, true)) {
            if (wsFrameHandlers.containsKey(path)) {
                throw new IllegalArgumentException("The specified path is already registered. Please unregister it first");
            } else {
                wsFrameHandlers.put(path, handler);
            }
        } else {
            throw new IllegalArgumentException("Illegal path. Must not contain .. and must start with /ws");
        }
    }

    /**
     * Deregisters a WS URI path
     *
     * @param path The path to deregister
     */
    public static void deregisterWsHandler(String path) {
        wsFrameHandlers.remove(path);
    }
}
