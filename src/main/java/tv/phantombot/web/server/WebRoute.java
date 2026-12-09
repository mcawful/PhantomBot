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

import java.util.function.Predicate;

import org.springframework.web.server.ServerWebExchange;

/**
 * A path of the web server, the sign-in check it is behind, the handler that answers it, and which of its requests never block
 * <p>
 * Like every registered path, the prefix also covers each longer path that starts with it, unless a longer prefix is registered
 * <p>
 * A request for which {@code nonBlocking} is {@code true} is handled on the web server's I/O thread, so the handler must not read files
 * or the database, or wait in any other way, while answering it. Every other request is handled on a worker thread
 *
 * @param prefix the path, starting with {@code /}
 * @param chain the sign-in check the path is behind
 * @param handler answers the requests that reach the path
 * @param nonBlocking tells which requests the handler answers without blocking
 *
 * @author mcawful
 */
public record WebRoute(String prefix, SignInChain chain, HttpRequestHandler handler, Predicate<ServerWebExchange> nonBlocking) {

    /**
     * A route whose requests may all block
     *
     * @param prefix the path, starting with {@code /}
     * @param chain the sign-in check the path is behind
     * @param handler answers the requests that reach the path
     */
    public WebRoute(String prefix, SignInChain chain, HttpRequestHandler handler) {
        this(prefix, chain, handler, WebHandlerRegistry.MAY_BLOCK);
    }
}
