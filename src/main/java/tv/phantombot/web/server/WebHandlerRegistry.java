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

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

/**
 * Holds the paths of the web server and the handler registered for each
 * <p>
 * A request goes to the handler of the longest registered path it starts with. HTTP requests are matched by their decoded path, websocket
 * connections by their raw URI, including the query. Each HTTP path is registered with the {@link SignInChain} it is behind, and with
 * a test of which of its requests are answered without blocking
 *
 * @author mcawful
 */
@Component
public final class WebHandlerRegistry {

    /**
     * The test of a path whose requests may all block
     */
    static final Predicate<ServerWebExchange> MAY_BLOCK = exchange -> false;

    /**
     * The HTTP handlers, by path
     */
    private final Map<String, HttpRequestHandler> httpHandlers = new ConcurrentHashMap<>();
    /**
     * The sign-in chains of the HTTP handlers, by path
     */
    private final Map<String, SignInChain> httpChains = new ConcurrentHashMap<>();
    /**
     * The tests of which requests the HTTP handlers answer without blocking, by path
     */
    private final Map<String, Predicate<ServerWebExchange>> httpNonBlocking = new ConcurrentHashMap<>();
    /**
     * The websocket handlers, by path
     */
    private final Map<String, WsFrameHandler> wsHandlers = new ConcurrentHashMap<>();

    /**
     * Registers a HTTP URI path to a {@link HttpRequestHandler} that needs no sign-in
     *
     * @param path The URI path to bind the handler to
     * @param handler The {@link HttpRequestHandler} that will handle the requests
     * @throws IllegalArgumentException If {@code path} is either already registered, or illegal
     * @see HTTPWSServer#validateUriPath(String, boolean)
     */
    public void registerHttpHandler(String path, HttpRequestHandler handler) {
        this.registerHttpHandler(path, SignInChain.OPEN, handler);
    }

    /**
     * Registers a HTTP URI path to a {@link HttpRequestHandler} behind a sign-in chain
     *
     * @param path The URI path to bind the handler to
     * @param chain The sign-in check of the requests to the path
     * @param handler The {@link HttpRequestHandler} that will handle the requests
     * @throws IllegalArgumentException If {@code path} is either already registered, or illegal
     * @see HTTPWSServer#validateUriPath(String, boolean)
     */
    public void registerHttpHandler(String path, SignInChain chain, HttpRequestHandler handler) {
        this.registerHttpHandler(path, chain, handler, MAY_BLOCK);
    }

    /**
     * Registers a HTTP URI path to a {@link HttpRequestHandler} behind a sign-in chain, with a test of which requests it answers
     * without blocking
     * <p>
     * A request that passes the test is handled on the web server's I/O thread; see {@link WebRoute}
     *
     * @param path The URI path to bind the handler to
     * @param chain The sign-in check of the requests to the path
     * @param handler The {@link HttpRequestHandler} that will handle the requests
     * @param nonBlocking Tells which requests the handler answers without blocking
     * @throws IllegalArgumentException If {@code path} is either already registered, or illegal
     * @see HTTPWSServer#validateUriPath(String, boolean)
     */
    public void registerHttpHandler(String path, SignInChain chain, HttpRequestHandler handler, Predicate<ServerWebExchange> nonBlocking) {
        if (!HTTPWSServer.validateUriPath(path, false)) {
            throw new IllegalArgumentException("Illegal path. Must not contain .. or /ws and must not attempt to access any part of /config other than /config/audio-hooks or /config/gif-alerts");
        }

        // The chain and the test are set first, so a request never finds the handler without them
        synchronized (this.httpHandlers) {
            if (this.httpHandlers.containsKey(path)) {
                throw new IllegalArgumentException("The specified path is already registered. Please unregister it first");
            }
            this.httpChains.put(path, chain);
            this.httpNonBlocking.put(path, nonBlocking);
            this.httpHandlers.put(path, handler);
        }
    }

    /**
     * Registers each path of a controller, in the order it lists them
     *
     * @param controller The controller
     * @throws IllegalArgumentException If a path is either already registered, or illegal
     */
    public void registerRoutes(WebController controller) {
        for (WebRoute route : controller.routes()) {
            this.registerHttpHandler(route.prefix(), route.chain(), route.handler(), route.nonBlocking());
        }
    }

    /**
     * Deregisters a HTTP URI path
     *
     * @param path The path to deregister
     */
    public void deregisterHttpHandler(String path) {
        synchronized (this.httpHandlers) {
            this.httpHandlers.remove(path);
            this.httpChains.remove(path);
            this.httpNonBlocking.remove(path);
        }
    }

    /**
     * Determines the registered path of the best {@link HttpRequestHandler} to use for a given path
     * <p>
     * This is the longest registered path that {@code decodedPath} starts with
     *
     * @param decodedPath The decoded path of the request
     * @return The registered path, or {@code null} if none was found or the path contains {@code ..} after one more decode
     */
    public String resolveHttpPath(String decodedPath) {
        if (decodedPath == null) {
            return null;
        }

        try {
            if (URLDecoder.decode(decodedPath, StandardCharsets.UTF_8).contains("..")) {
                return null;
            }
        } catch (IllegalArgumentException ex) {
            return null;
        }

        String bestMatch = longestPrefix(this.httpHandlers, decodedPath);
        return bestMatch.isEmpty() ? null : bestMatch;
    }

    /**
     * Returns the {@link HttpRequestHandler} registered for a path
     *
     * @param path The registered path
     * @return The handler; {@code null} if none is registered
     */
    public HttpRequestHandler getHttpHandler(String path) {
        return path == null ? null : this.httpHandlers.get(path);
    }

    /**
     * Returns the sign-in chain of a registered path
     *
     * @param path The registered path, as {@link #resolveHttpPath(String)} returns it
     * @return The chain; {@link SignInChain#OPEN} if the path is {@code null} or not registered
     */
    public SignInChain getHttpChain(String path) {
        return path == null ? SignInChain.OPEN : this.httpChains.getOrDefault(path, SignInChain.OPEN);
    }

    /**
     * Tells if the handler of a registered path answers a request without blocking
     *
     * @param path The registered path, as {@link #resolveHttpPath(String)} returns it
     * @param exchange The exchange of the request
     * @return {@code true} if the request can be handled on the web server's I/O thread; {@code false} if the path is {@code null} or not
     * registered
     */
    public boolean isNonBlocking(String path, ServerWebExchange exchange) {
        return path != null && this.httpNonBlocking.getOrDefault(path, MAY_BLOCK).test(exchange);
    }

    /**
     * Registers a WS URI path to a {@link WsFrameHandler}
     *
     * @param path The URI path to bind the handler to
     * @param handler The {@link WsFrameHandler} that will handle the requests
     * @throws IllegalArgumentException If {@code path} is either already registered, or illegal
     * @see HTTPWSServer#validateUriPath(String, boolean)
     */
    public void registerWsHandler(String path, WsFrameHandler handler) {
        if (!HTTPWSServer.validateUriPath(path, true)) {
            throw new IllegalArgumentException("Illegal path. Must not contain .. and must start with /ws");
        }

        if (this.wsHandlers.putIfAbsent(path, handler) != null) {
            throw new IllegalArgumentException("The specified path is already registered. Please unregister it first");
        }
    }

    /**
     * Deregisters a WS URI path
     *
     * @param path The path to deregister
     */
    public void deregisterWsHandler(String path) {
        this.wsHandlers.remove(path);
    }

    /**
     * Determines the registered path of the best {@link WsFrameHandler} to use for a given URI
     *
     * @param uri The raw URI of the handshake request
     * @return The registered path, or {@code ""} if none was found or the URI contains {@code ..}
     */
    public String resolveWsPath(String uri) {
        return uri.contains("..") ? "" : longestPrefix(this.wsHandlers, uri);
    }

    /**
     * Returns the {@link WsFrameHandler} registered for a path
     *
     * @param path The registered path
     * @return The handler; {@code null} if none is registered
     */
    public WsFrameHandler getWsHandler(String path) {
        return path == null ? null : this.wsHandlers.get(path);
    }

    /**
     * Finds the longest key of a map that a value starts with
     *
     * @param map The map
     * @param value The value
     * @return The key; {@code ""} if none matches
     */
    private static String longestPrefix(Map<String, ?> map, String value) {
        String bestMatch = "";

        for (String k : map.keySet()) {
            if (value.startsWith(k) && k.length() > bestMatch.length()) {
                bestMatch = k;
            }
        }

        return bestMatch;
    }
}
