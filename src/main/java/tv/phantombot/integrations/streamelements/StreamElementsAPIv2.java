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
package tv.phantombot.integrations.streamelements;

import java.net.URISyntaxException;

import org.json.JSONObject;

import tv.phantombot.integrations.IntegrationSettings;
import tv.phantombot.net.http.HttpClient;
import tv.phantombot.net.http.HttpClientResponse;
import tv.phantombot.net.http.HttpRequest;
import tv.phantombot.net.http.URIUtil;

import io.netty.handler.codec.http.HttpHeaderNames;
import io.netty.handler.codec.http.HttpHeaders;
import io.netty.handler.codec.http.HttpMethod;
import org.springframework.stereotype.Component;
import tv.phantombot.app.PhantomBotApplication;
import tv.phantombot.config.CaselessProperties;

/*
 * @author ScaniaTV
 */
@Component
public class StreamElementsAPIv2 {

    /**
     * The integration settings
     */
    private static final IntegrationSettings INTEGRATION_SETTINGS = new IntegrationSettings(CaselessProperties.instance());

    private static final String URL = "https://api.streamelements.com/kappa/v2";

    /**
     * Provides the instance of {@link StreamElementsAPIv2}
     *
     * @return the instance
     * @deprecated Inject {@link StreamElementsAPIv2} with Spring instead; this method is kept for scripts and for code outside the application context
     */
    @Deprecated
    public static StreamElementsAPIv2 instance() {
        return PhantomBotApplication.getBean(StreamElementsAPIv2.class);
    }

    /*
     * Builds the instance for this class.
     */
    private final CaselessProperties caselessProperties;

    private StreamElementsAPIv2(CaselessProperties caselessProperties) {
        this.caselessProperties = caselessProperties;

    }

    /*
     * Reads data from an API. In this case its tipeeestream.
     */
    @SuppressWarnings("UseSpecificCatch")
    private static JSONObject readJsonFromUrl(String endpoint) throws URISyntaxException {
        JSONObject jsonResult = new JSONObject("{}");
        HttpHeaders headers = HttpClient.createHeaders(HttpMethod.GET, true);
        headers.add(HttpHeaderNames.AUTHORIZATION, "Bearer " + getJWT());
        HttpClientResponse response = HttpClient.get(URIUtil.create(URL + endpoint), headers);

        if (response.hasJson()) {
            jsonResult = response.json();
            HttpRequest.generateJSONObject(jsonResult, true, "GET", "", endpoint, response.responseCode().code(), null, null);
        } else {
            jsonResult.put("error", response.responseBody());
            HttpRequest.generateJSONObject(jsonResult, true, "GET", "", endpoint, response.responseCode().code(), null, null);
        }

        return jsonResult;
    }

    private static String getJWT() {
        return INTEGRATION_SETTINGS.streamElementsJwt();
    }

    public static boolean hasJWT() {
        return !getJWT().isBlank();
    }

    private static String getID() {
        return INTEGRATION_SETTINGS.streamElementsId();
    }

    private static int getLimit() {
        return INTEGRATION_SETTINGS.streamElementsLimit();
    }

    /*
     * Pulls the 5 last donations from the API.
     *
     * @return  The last 5 donations from the api.
     */
    public JSONObject GetDonations() throws URISyntaxException {
        return readJsonFromUrl("/tips/" + getID()+ "?limit=" + getLimit());
    }
}
