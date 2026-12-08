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
package tv.phantombot.web.security.auth;

import org.springframework.http.HttpHeaders;
import org.springframework.web.server.ServerWebExchange;

import tv.phantombot.web.server.HttpServerPageHandler;

/**
 * The parts of a request that its sign-in is checked on, taken from the request before the check, so the check does not need the
 * request itself
 *
 * @param method the request method, for the log line of a check that fails with an exception
 * @param path the decoded path, for the same log line
 * @param requestUri the raw request URI, including the query string, as the path rule and the {@code webauth} parameter read it
 * @param headers the request headers, which carry the logins
 *
 * @author mcawful
 */
public record SignInRequest(String method, String path, String requestUri, HttpHeaders headers) {

    /**
     * Takes the parts of a request
     *
     * @param exchange the exchange
     * @return the parts
     */
    public static SignInRequest of(ServerWebExchange exchange) {
        return new SignInRequest(exchange.getRequest().getMethod().name(), HttpServerPageHandler.decodedPath(exchange),
                HttpServerPageHandler.rawUri(exchange), exchange.getRequest().getHeaders());
    }

    /**
     * Leaves the headers out, since they carry the logins
     *
     * @return the method and the path
     */
    @Override
    public String toString() {
        return "SignInRequest[" + this.method + " " + this.path + "]";
    }
}
