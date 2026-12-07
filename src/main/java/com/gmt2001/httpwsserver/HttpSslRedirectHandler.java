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

import io.netty.handler.codec.http.HttpResponseStatus;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * Redirects HTTP requests to HTTPS, when SSL is enabled
 * <p>
 * Only added to the filters when TLS is on. Requests over TLS and WebSocket paths are passed on untouched
 *
 * @author gmt2001
 */
public class HttpSslRedirectHandler implements WebFilter {

    private static final List<String> ALLOWNONSSLPATHS = List.of(
            "/addons",
            "/alerts",
            "/common",
            "/config/audio-hooks",
            "/config/clips",
            "/config/emotes",
            "/config/gif-alerts",
            "/favicon",
            "/obs/poll-chart",
            "/presence"
            );

    /**
     * Default Constructor
     */
    HttpSslRedirectHandler() {
        super();
    }

    /**
     * Redirects non-SSL requests to SSL
     * <p>
     * Allowed without SSL: the paths in the allow list, and requests with an {@code X-Forwarded-Host} or {@code CF-Ray} header. Otherwise the
     * request gets {@code 301 MOVED PERMANENTLY} to {@code https://<Host><uri>}, or {@code 403 FORBIDDEN} if there is no {@code Host}
     *
     * @param exchange The exchange
     * @param chain The rest of the filters
     * @return Completes when the request has been handled
     */
    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String rawUri = HttpServerPageHandler.rawUri(exchange);

        if (HTTPWSServer.isSecureConnection(exchange.getRequest()) || HttpServerPageHandler.isWebSocketPath(rawUri)) {
            return chain.filter(exchange);
        }

        String path;

        try {
            path = HttpServerPageHandler.decodedPath(exchange);
        } catch (IllegalArgumentException ex) {
            com.gmt2001.Console.debug.printOrLogStackTrace(ex);
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.BAD_REQUEST);
        }

        boolean allowNonSsl = false;

        for (String u : ALLOWNONSSLPATHS) {
            if (path.startsWith(u)) {
                allowNonSsl = true;
                break;
            }
        }

        HttpHeaders headers = exchange.getRequest().getHeaders();

        if (headers.containsHeader(HTTPWSServer.HEADER_X_FORWARDED_HOST) || headers.containsHeader(HTTPWSServer.HEADER_CF_RAY)) {
            allowNonSsl = true;
        }

        if (allowNonSsl) {
            return chain.filter(exchange);
        }

        String host = headers.getFirst(HttpHeaders.HOST);

        if (host != null && !host.isBlank()) {
            String uri = "https://" + host + rawUri;

            com.gmt2001.Console.debug.println("301: " + uri);

            HttpHeaders extraHeaders = null;
            String origin = headers.getFirst(HttpHeaders.ORIGIN);
            if (origin != null) {
                extraHeaders = new HttpHeaders();
                extraHeaders.set(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, origin);
            }

            return HttpServerPageHandler.sendRedirect(exchange, HttpResponseStatus.MOVED_PERMANENTLY, uri, extraHeaders);
        } else {
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.FORBIDDEN, "HTTPS Required");
        }
    }
}
