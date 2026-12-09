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

import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Represents a handler for HTTP requests
 *
 * @author gmt2001
 */
public interface HttpRequestHandler {

    /**
     * Registers this {@link HttpRequestHandler} with the {@link HttpServerPageHandler}
     * <p>
     * A handler of a {@link WebRoute} is registered by {@link WebHandlerRegistry#registerRoutes(WebController)} and keeps this default, which
     * registers nothing
     *
     * @return this handler
     */
    default HttpRequestHandler register() {
        return this;
    }

    /**
     * Handles the HTTP request and sends a response back to the client
     * <p>
     * Runs only after Spring Security allowed the request, on a worker thread, so it may block. A request that the handler's
     * {@link WebRoute} marks as answered without blocking is handled on the web server's I/O thread instead, and must not block
     *
     * @param exchange The exchange of the request
     * @param body The full request body (at most 64 KiB); an empty array if there is none
     * @return Completes when the response has been sent, usually one of the helpers in {@link HttpServerPageHandler}
     */
    Mono<Void> handleRequest(ServerWebExchange exchange, byte[] body);
}
