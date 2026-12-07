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

import java.nio.channels.ClosedChannelException;

import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebExceptionHandler;
import org.springframework.web.util.DisconnectedClientHelper;

import reactor.core.publisher.Mono;

/**
 * Answers a {@link PbHttpException} with the server's error page, and writes one line for it to the debug log:
 * {@code <code> <method>: <path>}. Every other exception is passed on unchanged
 *
 * @author mcawful
 */
public final class PbErrorWebExceptionHandler implements WebExceptionHandler {

    /**
     * {@inheritDoc}
     */
    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable ex) {
        if (!(ex instanceof PbHttpException error)) {
            return Mono.error(ex);
        }

        String path;
        try {
            path = HttpServerPageHandler.decodedPath(exchange);
        } catch (IllegalArgumentException e) {
            path = HttpServerPageHandler.rawUri(exchange);
        }

        tv.phantombot.console.debug.println(error.status().code() + " " + exchange.getRequest().getMethod().name() + ": " + path);
        if (error.getCause() != null) {
            tv.phantombot.console.debug.printStackTrace(error.getCause());
        }

        if (exchange.getResponse().isCommitted() || error.getCause() instanceof ClosedChannelException
                || DisconnectedClientHelper.isClientDisconnectedException(error.getCause())) {
            // The client left, or already has part of the answer, so there is nothing to answer
            return Mono.empty();
        }

        return HttpServerPageHandler.sendHttpResponse(exchange, error.status(), error.detail(), null, null);
    }
}
