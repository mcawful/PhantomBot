/* astyle --style=java --indent=spaces=4 */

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
package tv.phantombot.integrations.streamlabs;

import java.net.URISyntaxException;

import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONStringer;

import tv.phantombot.net.http.HttpClient;
import tv.phantombot.net.http.HttpClientResponse;
import tv.phantombot.net.http.HttpRequest;
import tv.phantombot.net.http.URIUtil;

import io.netty.handler.codec.http.HttpHeaderNames;
import io.netty.handler.codec.http.HttpHeaders;
import io.netty.handler.codec.http.HttpMethod;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import tv.phantombot.config.CaselessProperties;
import tv.phantombot.config.CaselessProperties.Transaction;
import tv.phantombot.PhantomBot;
import tv.phantombot.app.PhantomBotApplication;

/*
 * Communicates with the StreamLabs API
 *
 * @author illusionaryone
 */
@Component
public class StreamLabsAPI {

    private static final String APIURL = "https://streamlabs.com/api/v2.0";
    private String sCurrencyCode = "";

    /**
     * Provides the instance of {@link StreamLabsAPI}
     *
     * @return the instance
     * @deprecated Inject {@link StreamLabsAPI} with Spring instead; this method is kept for scripts and for code outside the application context
     */
    @Deprecated
    public static StreamLabsAPI instance() {
        return PhantomBotApplication.getBean(StreamLabsAPI.class);
    }

    private final CaselessProperties caselessProperties;
    private final ObjectProvider<PhantomBot> phantomBotProvider;

    private StreamLabsAPI(CaselessProperties caselessProperties, ObjectProvider<PhantomBot> phantomBotProvider) {
        this.caselessProperties = caselessProperties;
        this.phantomBotProvider = phantomBotProvider;

        if (this.phantomBotProvider.getObject().getDataStore().HasKey("donations", "", "currencycode")) {
            this.SetCurrencyCode(this.phantomBotProvider.getObject().getDataStore().GetString("donations", "", "currencycode"));
        }
    }

    private static JSONObject readJsonFromUrl(String urlAddress) throws JSONException, URISyntaxException {
        return readJsonFromUrl(urlAddress, null, HttpMethod.GET);
    }

    private static JSONObject readJsonFromUrl(String urlAddress, String postString) throws JSONException, URISyntaxException {
        return readJsonFromUrl(urlAddress, postString, HttpMethod.POST);
    }

    private static JSONObject readJsonFromUrl(String endpoint, String body, HttpMethod method) throws JSONException, URISyntaxException {
        JSONObject jsonResult = new JSONObject("{}");
        HttpHeaders headers = HttpClient.createHeaders(method, true);

        headers.set(HttpHeaderNames.AUTHORIZATION, "Bearer " + getAccessToken());

        HttpClientResponse response = HttpClient.request(method, URIUtil.create(APIURL + endpoint), headers, body);

        if (response.hasJson()) {
            jsonResult = response.json();
            HttpRequest.generateJSONObject(jsonResult, true, method.name(), "", endpoint, response.responseCode().code(), null, null);
        } else {
            jsonResult.put("error", response.responseBody());
            HttpRequest.generateJSONObject(jsonResult, true, method.name(), "", endpoint, response.responseCode().code(), null, null);
        }

        return jsonResult;
    }

    /**
     * @botproperty streamlabskey - The access token for retrieving donations from StreamLabs
     * @botpropertycatsort streamlabskey 20 260 StreamLabs
     */
    private static String getAccessToken() {
        return CaselessProperties.instance().getProperty("streamlabskey", CaselessProperties.instance().getProperty("twitchalertskey", ""));
    }

    public static boolean hasAccessToken() {
        return !getAccessToken().isBlank();
    }

    /**
     * @botproperty streamlabslimit - The maximum number of donations to pull from StreamLabs when updating. Default `5`
     * @botpropertycatsort streamlabslimit 30 260 StreamLabs
     */
    public static int getDonationPullLimit() {
        return CaselessProperties.instance().getPropertyAsInt("streamlabslimit", CaselessProperties.instance().getPropertyAsInt("twitchalertslimit", 5));
    }

    /*
     * Sets a new currency code to convert all records to.
     *
     * @param sCurrencyCode
     */
    public void SetCurrencyCode(String sCurrencyCode) {
        this.sCurrencyCode = sCurrencyCode;
    }

    /**
     * Attempts to authorize the user and obtain an access token
     *
     * @param clientId The client ID
     * @param clientSecret The client secret
     * @param redirectUri The redirect URI that received the code
     * @param code The code to exchange for an access token
     * @return {@code true} if an access token was obtained and saved
     * @throws JSONException
     * @throws URISyntaxException
     */
    public static boolean authorize(String clientId, String clientSecret, String redirectUri, String code) throws JSONException, URISyntaxException {
        JSONStringer jsr = new JSONStringer();
        jsr.object()
        .key("grant_type").value("authorization_code")
        .key("client_id").value(clientId)
        .key("client_secret").value(clientSecret)
        .key("redirect_uri").value(redirectUri)
        .key("code").value(code)
        .endObject();
        JSONObject response = readJsonFromUrl("/token", jsr.toString());

        if (response.has("access_token")) {
            Transaction t = CaselessProperties.instance().startTransaction();
            t.setProperty("streamlabskey", response.getString("access_token"));
            t.commit();
            return true;
        }

        return false;
    }

    /*
     * Pulls donation information.
     *
     * @return donationsObject
     */
    public JSONObject GetDonations(int lastId) throws JSONException, URISyntaxException {
        return readJsonFromUrl("/donations?limit=" + getDonationPullLimit()
                + "&currency=" + this.sCurrencyCode + (lastId > 0 ? "&after=" + lastId : ""));
    }
}
