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
package tv.phantombot.twitch.auth;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.json.JSONObject;
import org.springframework.stereotype.Component;

import io.netty.handler.codec.http.HttpHeaderNames;
import io.netty.handler.codec.http.HttpHeaderValues;
import io.netty.handler.codec.http.HttpHeaders;
import tv.phantombot.net.http.HttpClient;
import tv.phantombot.net.http.HttpClientResponse;
import tv.phantombot.net.http.URIUtil;

/**
 * Asks Twitch for tokens of the bot's Twitch application: a user token for an authorization code, a new user token for a refresh token,
 * and an app token
 * <p>
 * The Client ID, Client Secret, code and refresh token are sent as a form in the body of the request
 *
 * @author mcawful
 */
@Component
public class TwitchTokenEndpoint {

    /**
     * Twitch's OAuth server
     */
    private static final String BASE_URL = "https://id.twitch.tv/oauth2";
    /**
     * The fields of an answer that hold a token
     */
    private static final List<String> TOKEN_FIELDS = List.of("access_token", "refresh_token");
    /**
     * The lifetime, in seconds, of a token whose answer does not say
     */
    private static final int DEFAULT_EXPIRE_TIME = 15000;
    /**
     * The address the requests go to, without {@code /token}
     */
    private final String baseUrl;

    /**
     * Constructor, for Twitch's OAuth server
     */
    TwitchTokenEndpoint() {
        this(BASE_URL);
    }

    /**
     * Constructor, for another server, such as a test server
     *
     * @param baseUrl the address the requests go to, without {@code /token}
     */
    TwitchTokenEndpoint(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    /**
     * Asks for a user token for an authorization code
     *
     * @param clientId the Client ID
     * @param clientSecret the Client Secret
     * @param code the code Twitch gave the OAuth page
     * @param redirectUri the address the OAuth page sent the user to Twitch with
     * @return the answer; on a failure without an answer, an object with {@code error} and {@code message}
     */
    public JSONObject authorizationCode(String clientId, String clientSecret, String code, String redirectUri) {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("client_id", clientId);
        form.put("client_secret", clientSecret);
        form.put("code", code);
        form.put("grant_type", "authorization_code");
        form.put("redirect_uri", redirectUri);
        return this.request(form);
    }

    /**
     * Asks for a new user token for a refresh token
     *
     * @param clientId the Client ID
     * @param clientSecret the Client Secret
     * @param refreshToken the refresh token
     * @return the answer; on a failure without an answer, an object with {@code error} and {@code message}
     */
    public JSONObject refreshToken(String clientId, String clientSecret, String refreshToken) {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("client_id", clientId);
        form.put("client_secret", clientSecret);
        form.put("refresh_token", refreshToken);
        form.put("grant_type", "refresh_token");
        return this.request(form);
    }

    /**
     * Asks for an app token
     *
     * @param clientId the Client ID
     * @param clientSecret the Client Secret
     * @return the answer; on a failure without an answer, an object with {@code error} and {@code message}
     */
    public JSONObject clientCredentials(String clientId, String clientSecret) {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("client_id", clientId);
        form.put("client_secret", clientSecret);
        form.put("grant_type", "client_credentials");
        return this.request(form);
    }

    /**
     * Sends a token request
     *
     * @param form the fields of the form
     * @return the answer; on a failure without an answer, an object with {@code error} and {@code message}
     */
    private JSONObject request(Map<String, String> form) {
        try {
            URI url = URIUtil.create(this.baseUrl + "/token");
            HttpHeaders headers = HttpClient.createHeaders(true, false);
            headers.set(HttpHeaderNames.ACCEPT, HttpHeaderValues.APPLICATION_JSON);

            HttpClientResponse response = HttpClient.post(url, headers, form);

            tv.phantombot.console.debug.println(response.responseCode());

            return response.jsonOrThrow();
        } catch (Exception ex) {
            tv.phantombot.console.debug.printStackTrace(ex);
            return new JSONObject().put("error", "Internal").put("message", ex.toString()).put("status", 0);
        }
    }

    /**
     * Returns when the token in an answer expires
     *
     * @param answer the answer
     * @return the time, in milliseconds since the epoch: {@code expires_in} seconds from now, or 15000 seconds if the answer does not
     * say
     */
    public static long expiresAt(JSONObject answer) {
        return System.currentTimeMillis() + answer.optInt("expires_in", DEFAULT_EXPIRE_TIME) * 1000L;
    }

    /**
     * Returns an answer as text with the value of each token replaced, so it can be logged or shown
     *
     * @param answer the answer
     * @return the text
     */
    public static String withoutTokens(JSONObject answer) {
        JSONObject copy = new JSONObject(answer.toString());
        for (String field : TOKEN_FIELDS) {
            if (copy.has(field)) {
                copy.put(field, "[hidden]");
            }
        }
        return copy.toString();
    }
}
