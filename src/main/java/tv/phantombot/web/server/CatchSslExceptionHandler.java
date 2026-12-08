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

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;

/**
 *
 * @author gmt2001
 */
public class CatchSslExceptionHandler extends ChannelInboundHandlerAdapter {

    private final TlsContextService tls;

    /**
     * Constructor
     *
     * @param tls replaces the self-signed certificate when a client refuses it
     */
    public CatchSslExceptionHandler(TlsContextService tls) {
        this.tls = tls;
    }

    /**
     * Handles exceptions that are thrown up the stack
     *
     * @param ctx The {@link ChannelHandlerContext} of the session
     * @param cause The exception
     */
    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        String message = cause.getMessage() == null ? "" : cause.getMessage();
        if (cause.getClass().equals(java.security.cert.CertificateExpiredException.class)
                || cause.getClass().equals(java.security.cert.CertPathValidatorException.class)
                || message.contains("no cipher suites in common")
                || message.contains("unable to find valid certification path")) {
            this.tls.generateAutoSsl(true);
        }
        ctx.fireExceptionCaught(cause);
    }
}
