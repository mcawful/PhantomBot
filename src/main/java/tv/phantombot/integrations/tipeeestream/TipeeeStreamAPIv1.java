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

 /*
 * @author ScaniaTV
 */
package tv.phantombot.integrations.tipeeestream;

import java.net.URISyntaxException;

import org.json.JSONException;
import org.json.JSONObject;

import tv.phantombot.net.http.HttpClient;
import tv.phantombot.net.http.HttpClientResponse;
import tv.phantombot.net.http.HttpRequest;
import tv.phantombot.net.http.URIUtil;

import org.springframework.stereotype.Component;
import tv.phantombot.app.PhantomBotApplication;
import tv.phantombot.config.CaselessProperties;

@Component
public class TipeeeStreamAPIv1 {

    private static final String URL = "https://api.tipeeestream.com/v1.0/events.json";

    /**
     * Provides the instance of {@link TipeeeStreamAPIv1}
     *
     * @return the instance
     * @deprecated Inject {@link TipeeeStreamAPIv1} with Spring instead; this method is kept for scripts and for code outside the application context
     */
    @Deprecated
    public static TipeeeStreamAPIv1 instance() {
        return PhantomBotApplication.getBean(TipeeeStreamAPIv1.class);
    }

    /*
     * Builds the instance for this class.
     */
    private final CaselessProperties caselessProperties;

    private TipeeeStreamAPIv1(CaselessProperties caselessProperties) {
        this.caselessProperties = caselessProperties;

    }

    /*
     * Reads data from an API. In this case its tipeeestream.
     */
    private static JSONObject readJsonFromUrl(String endpoint) throws JSONException, URISyntaxException {
        JSONObject jsonResult = new JSONObject("{}");
        HttpClientResponse response = HttpClient.get(URIUtil.create(endpoint));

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
     * @botproperty tipeeestreamkey - The access token for retrieving donations from TipeeeStream
     * @botpropertycatsort tipeeestreamkey 20 220 TipeeeStream
     */
    private static String getOauth() {
        return CaselessProperties.instance().getProperty("tipeeestreamkey", "");
    }

    public static boolean hasOauth() {
        return !getOauth().isBlank();
    }

    /**
     * @botproperty tipeeestreamlimit - The maximum number of donations to pull from TipeeeStream when updating. Default `5`
     * @botpropertycatsort tipeeestreamlimit 30 220 TipeeeStream
     */
    private int getLimit() {
        return this.caselessProperties.getPropertyAsInt("tipeeestreamlimit", 5);
    }

    /*
     * Pulls the 5 last donations from the API.
     *
     * @return  The last 5 donations from the api.
     */
    public JSONObject GetDonations() throws JSONException, URISyntaxException {
        return readJsonFromUrl(URL + "?apiKey=" + getOauth() + "&type[]=donation&limit=" + getLimit());
    }
}
