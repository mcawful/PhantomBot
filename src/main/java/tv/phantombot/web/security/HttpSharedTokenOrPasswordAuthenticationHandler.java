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
package tv.phantombot.web.security;

import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.http.HttpHeaders;

import tv.phantombot.util.crypto.Digest;

/**
 * Checks password and token-based credentials
 *
 * The token must be in one of the following locations to succeed: - The header {@code webauth} - The query parameter {@code webauth}
 *
 * The password must be in the header {@code password} to succeed
 * <p>
 * This class only checks credentials. {@link WebSecurityConfiguration} sends the response when a request is refused
 *
 * @author gmt2001
 * @deprecated Inject {@link PanelSignInService}
 */
@Deprecated
public class HttpSharedTokenOrPasswordAuthenticationHandler {

    /**
     * The authorization token that grants access
     */
    private final String token;
    /**
     * The password that grants access
     */
    private final String password;

    /**
     * NoArg default for webauth query param
     */
    private static final List<String> NOARG = List.of("");

    /**
     * Constructor
     *
     * @param token The authorization token that grants access
     * @param password The password that also grants access; {@code null} for none
     */
    public HttpSharedTokenOrPasswordAuthenticationHandler(String token, String password) {
        this.token = token;
        this.password = password;
    }

    /**
     * Checks if a request has valid credentials in its headers or its {@code webauth} query parameter
     *
     * @param headers The {@link HttpHeaders} of the request
     * @param queryParameters The query parameters of the request
     * @return {@code true} if authorized
     */
    public boolean isAuthorized(HttpHeaders headers, Map<String, List<String>> queryParameters) {
        String auth3 = queryParameters.getOrDefault("webauth", NOARG).get(0);

        return this.isAuthorized(headers) || Digest.secretEquals(auth3, token);
    }

    /**
     * Checks if the {@code password} or {@code webauth} header has valid credentials
     *
     * @param headers The {@link HttpHeaders} to check
     * @return {@code true} if authorized
     */
    public boolean isAuthorized(HttpHeaders headers) {
        String auth1 = headers.getFirst("password");
        String auth2 = headers.getFirst("webauth");

        return (password != null && (Digest.secretEquals(auth1, password) || Digest.secretEquals(auth1, "oauth:" + password)))
                || Digest.secretEquals(auth2, token);
    }

    /**
     * Calculates the hash code of this handler
     *
     * @return The hash code
     */
    @Override
    public int hashCode() {
        return Objects.hash(token, password);
    }

    /**
     * Checks if another object is a handler with the same credentials
     *
     * @param obj The other object
     * @return {@code true} if equal
     */
    @Override
    public boolean equals(Object obj) {
        if (this == obj)
            return true;
        if (obj == null)
            return false;
        if (getClass() != obj.getClass())
            return false;
        HttpSharedTokenOrPasswordAuthenticationHandler other = (HttpSharedTokenOrPasswordAuthenticationHandler) obj;
        return Objects.equals(token, other.token) && Objects.equals(password, other.password);
    }
}
