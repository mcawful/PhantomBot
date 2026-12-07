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

import java.nio.charset.StandardCharsets;

import io.netty.handler.codec.http.HttpResponseStatus;

/**
 * Ends a request with an error status. {@link PbErrorWebExceptionHandler} answers it with the server's error page, through
 * {@link HttpServerPageHandler#sendHttpResponse(org.springframework.web.server.ServerWebExchange, HttpResponseStatus, byte[], String, HttpHeaders)}
 * <p>
 * Use as: {@code return Mono.error(new PbHttpException(HttpResponseStatus.NOT_FOUND));}
 *
 * @author mcawful
 */
public final class PbHttpException extends RuntimeException {

    private static final long serialVersionUID = 1L;
    private final transient HttpResponseStatus status;
    private final byte[] detail;

    /**
     * Constructor
     *
     * @param status the status to answer with
     */
    public PbHttpException(HttpResponseStatus status) {
        this(status, null, null);
    }

    /**
     * Constructor
     *
     * @param status the status to answer with
     * @param cause the exception that caused the error, written to the debug log
     */
    public PbHttpException(HttpResponseStatus status, Throwable cause) {
        this(status, null, cause);
    }

    /**
     * Constructor
     *
     * @param status the status to answer with
     * @param detail the text shown on the error page after the status, or {@code null}
     */
    public PbHttpException(HttpResponseStatus status, String detail) {
        this(status, detail, null);
    }

    /**
     * Constructor
     *
     * @param status the status to answer with
     * @param detail the text shown on the error page after the status, or {@code null}
     * @param cause the exception that caused the error, written to the debug log, or {@code null}
     */
    private PbHttpException(HttpResponseStatus status, String detail, Throwable cause) {
        super(status.toString(), cause, false, false);
        this.status = status;
        this.detail = detail == null ? null : detail.getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Returns the status to answer with
     *
     * @return the status
     */
    public HttpResponseStatus status() {
        return this.status;
    }

    /**
     * Returns the text shown on the error page after the status
     *
     * @return the detail, or {@code null}
     */
    public byte[] detail() {
        return this.detail;
    }
}
