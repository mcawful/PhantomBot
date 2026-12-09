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
import tv.phantombot.net.http.RequestResultFields;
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
    private final IntegrationSettings integrationSettings;

    private StreamElementsAPIv2(CaselessProperties caselessProperties, IntegrationSettings integrationSettings) {
        this.caselessProperties = caselessProperties;
        this.integrationSettings = integrationSettings;

    }

    /*
     * Reads data from an API. In this case its tipeeestream.
     */
    @SuppressWarnings("UseSpecificCatch")
    private JSONObject readJsonFromUrl(String endpoint) throws URISyntaxException {
        JSONObject jsonResult = new JSONObject("{}");
        HttpHeaders headers = HttpClient.createHeaders(HttpMethod.GET, true);
        headers.add(HttpHeaderNames.AUTHORIZATION, "Bearer " + getJWT());
        HttpClientResponse response = HttpClient.get(URIUtil.create(URL + endpoint), headers);

        if (response.hasJson()) {
            jsonResult = response.json();
            RequestResultFields.put(jsonResult, true, "GET", "", endpoint, response.responseCode().code(), null, null);
        } else {
            jsonResult.put("error", response.responseBody());
            RequestResultFields.put(jsonResult, true, "GET", "", endpoint, response.responseCode().code(), null, null);
        }

        return jsonResult;
    }

    private String getJWT() {
        return this.integrationSettings.streamElementsJwt();
    }

    public boolean hasJWT() {
        return !getJWT().isBlank();
    }

    private String getID() {
        return this.integrationSettings.streamElementsId();
    }

    private int getLimit() {
        return this.integrationSettings.streamElementsLimit();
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
