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

    /**
     * @botproperty streamelementsjwt - The JWT token for retrieving donations from StreamElements
     * @botpropertycatsort streamelementsjwt 20 210 StreamElements
     */
    private static String getJWT() {
        return CaselessProperties.instance().getProperty("streamelementsjwt", "");
    }

    public static boolean hasJWT() {
        return !getJWT().isBlank();
    }

    /**
     * @botproperty streamelementsid - The user id for retrieving donations from StreamElements
     * @botpropertycatsort streamelementsid 10 210 StreamElements
     */
    private static String getID() {
        return CaselessProperties.instance().getProperty("streamelementsid", "");
    }

    /**
     * @botproperty streamelementslimit - The maximum number of donations to pull from StreamElements when updating. Default `5`
     * @botpropertycatsort streamelementslimit 30 210 StreamElements
     */
    private static int getLimit() {
        return CaselessProperties.instance().getPropertyAsInt("streamelementslimit", 5);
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
