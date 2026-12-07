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

import io.netty.handler.ssl.OptionalSslHandler;
import io.netty.handler.ssl.SslContext;

/**
 * Accepts both TLS and plain HTTP connections on the same port, when SSL is enabled
 * <p>
 * A TLS connection gets an {@link io.netty.handler.ssl.SslHandler} in place of this handler; a plain connection is passed on as it is, and
 * {@link HttpSslRedirectHandler} and the WebSocket handler tell it apart because the request has no SSL info
 *
 * @author gmt2001
 */
public class HttpOptionalSslHandler extends OptionalSslHandler {

    /**
     * Constructor
     *
     * @param sslContext The {@link SslContext} for this connection
     */
    HttpOptionalSslHandler(SslContext sslContext) {
        super(sslContext);
    }
}
