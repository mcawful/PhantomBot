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

import java.util.List;

import tv.phantombot.app.PhantomBotApplication;

/**
 * Static methods kept for addons. The WebSocket connections are run by {@link WebSocketFront}, kept by {@link WsSessionRegistry}, and the
 * handlers are registered with {@link WebHandlerRegistry}
 *
 * @author gmt2001
 */
public final class WebSocketFrameHandler {

    /**
     * Static class
     */
    private WebSocketFrameHandler() {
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
