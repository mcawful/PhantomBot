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
package tv.phantombot.integrations.youtube;

import java.net.URLEncoder;
import java.nio.charset.Charset;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import tv.phantombot.PhantomBot;
import tv.phantombot.app.PhantomBotApplication;
import tv.phantombot.config.CaselessProperties;
import tv.phantombot.net.http.HttpClient;
import tv.phantombot.net.http.HttpClientResponse;
import tv.phantombot.net.http.HttpRequest;
import tv.phantombot.net.http.URIUtil;

/**
 * Communicates with YouTube via the version 3 API
 */
@Component
public class YouTubeAPIv3 {

    private String apikey = "";

    /**
     * Provides the instance of {@link YouTubeAPIv3}
     *
     * @return the instance
     * @deprecated Inject {@link YouTubeAPIv3} with Spring instead; this method is kept for scripts and for code outside the application context
     */
    @Deprecated
    public static YouTubeAPIv3 instance() {
        return PhantomBotApplication.getBean(YouTubeAPIv3.class);
    }

    private final CaselessProperties caselessProperties;
    private final ObjectProvider<PhantomBot> phantomBotProvider;

    /**
     * Constructor
     *
     * @param caselessProperties the {@link CaselessProperties}
     * @param phantomBotProvider provides the {@link PhantomBot}
     */
    private YouTubeAPIv3(CaselessProperties caselessProperties, ObjectProvider<PhantomBot> phantomBotProvider) {
        this.caselessProperties = caselessProperties;
        this.phantomBotProvider = phantomBotProvider;
    }

    /**
     * Sets the API key, if one is set in the properties
     */
    public void start() {
        /* Set the YouTube API Key if provided. */
        /**
         * @botproperty youtubekey - The access token for YouTube APIv3
         * @botpropertycatsort youtubekey 10 230 YouTube
         * @botpropertyrestart youtubekey
         */
        if (!this.caselessProperties.getProperty("youtubekey", "").isEmpty()) {
            tv.phantombot.console.debug.println("Init YT API");
            this.SetAPIKey(this.caselessProperties.getProperty("youtubekey", ""));
        }
    }

    @SuppressWarnings({"SleepWhileInLoop", "UseSpecificCatch"})
    private JSONObject GetData(String urlAddress) throws JSONException {
        JSONObject jsonResult = new JSONObject("{}");

        try {
            HttpClientResponse resp = HttpClient.get(URIUtil.create(urlAddress));
            boolean success = false;
            if (resp.hasJson()) {
                String jsonText = resp.responseBody();
                jsonResult = new JSONObject(jsonText);

                success = true;
                /* If the JSON was properly parsed then we may have received back a proper error JSON payload from YouTube. */
                if (jsonResult.has("error")) {
                    if (jsonResult.getJSONObject("error").has("errors")) {
                        JSONArray jaerror = jsonResult.getJSONObject("error").getJSONArray("errors");
                        if (jaerror.getJSONObject(0).has("reason") && jaerror.getJSONObject(0).has("domain")) {
                            tv.phantombot.console.err.println("YouTubeAPIv3 Error: [Domain] " + jaerror.getJSONObject(0).getString("domain")
                                    + " [Reason] " + jaerror.getJSONObject(0).getString("reason")
                                    + " [Message] " + jaerror.getJSONObject(0).optString("message", "none"));
                        }
                    }
                }
            } else {
                jsonResult = new JSONObject();
                jsonResult.put("code", resp.responseCode().code());
                jsonResult.put("status", resp.responseCode().reasonPhrase());
                jsonResult.put("error", resp.responseBody() == null ? "" : resp.responseBody());
            }
            HttpRequest.generateJSONObject(jsonResult, success, "GET", "", urlAddress, resp.responseCode().code(), null, null);
        } catch (Exception ex) {
            HttpRequest.generateJSONObject(jsonResult, false, "GET", "", urlAddress, 0, ex.getClass().getName(), ex.getMessage());
            tv.phantombot.console.err.printStackTrace(ex);
        }
        tv.phantombot.console.debug.logln(jsonResult.toString().replaceAll(apikey, "xxx"));
        return (jsonResult);
    }

    public void SetAPIKey(String apikey) {
        this.apikey = apikey;
    }

    public String[] SearchForVideo(String q) throws JSONException {
        tv.phantombot.console.debug.println("Query = [" + q + "]");

        if (q.contains("v=") | q.contains("?v=")) {
            q = q.substring(q.indexOf("v=") + 2, q.indexOf("v=") + 13);
        }
        Pattern pattern = Pattern.compile(".*(?:youtu.be\\/|v\\/|u\\/\\w\\/|embed\\/|watch\\?v=)([^#\\&\\?^\\s]*).*");
        Matcher matcher = pattern.matcher(q);

        if (matcher.matches()) {
            q = matcher.group(1);
        }

        JSONObject j = GetData("https://www.youtube.com/oembed?url=https://www.youtube.com/watch?v=" + URLEncoder.encode(q, Charset.forName("UTF-8")) + "&format=json");
        if (j.getBoolean("_success") && !j.toString().contains("Bad Request") && !j.toString().contains("Not Found")) {
            if (j.toString().contains("Unauthorized")) {
                tv.phantombot.console.debug.println("URL Check Returned Unauthorized (Video Marked Private)");

                return new String[]{q, "Video Marked Private", ""};
            }

            if (j.getInt("_http") == 200) {
                try {
                    tv.phantombot.console.debug.println("URL Check Success");

                    String a = j.getString("title");
                    return new String[]{q, a, ""};
                } catch (JSONException ex) {
                    tv.phantombot.console.err.printStackTrace(ex);

                    return new String[]{"", "", ""};
                }
            }
        } else {
            q = URLEncoder.encode(q, Charset.forName("UTF-8"));

            JSONObject j2 = GetData("https://www.googleapis.com/youtube/v3/search?q=" + q + "&key=" + apikey + "&type=video&part=snippet&maxResults=1");
            if (j2.getBoolean("_success")) {
                updateQuota(100L);
                if (j2.getInt("_http") == 200) {
                    JSONObject pageInfo = j2.getJSONObject("pageInfo");
                    if (pageInfo.getInt("totalResults") == 0) {
                        tv.phantombot.console.debug.println("Search API Called: No Results");

                        return new String[]{q, "No Search Results Found", ""};
                    }

                    JSONArray a = j2.getJSONArray("items");
                    if (a.length() > 0) {
                        JSONObject it = a.getJSONObject(0);

                        JSONObject id = it.getJSONObject("id");
                        JSONObject sn = it.getJSONObject("snippet");

                        tv.phantombot.console.debug.println("Search API Success");

                        return new String[]{id.getString("videoId"), sn.getString("title"), sn.getString("channelTitle")};
                    } else {
                        tv.phantombot.console.debug.println("Search API Fail: Length == 0");

                        return new String[]{"", "", ""};
                    }
                } else {
                    tv.phantombot.console.debug.println("Search API Fail: HTTP Code " + j2.getInt("_http"));

                    return new String[]{"", "", ""};
                }
            } else {
                tv.phantombot.console.debug.println("Search API Fail: Returned Failure");

                return new String[]{"", "", ""};
            }
        }

        tv.phantombot.console.debug.println("URL Check Fatal Error");

        return new String[]{"", "", ""};
    }

    public int[] GetVideoLength(String id) throws JSONException {
        return this.GetVideoLength(id, false);
    }

    public int[] GetVideoLength(String id, boolean isRetry) throws JSONException {
        tv.phantombot.console.debug.println("Query = [" + id + "]");

        JSONObject j = GetData("https://www.googleapis.com/youtube/v3/videos?id=" + id + "&key=" + apikey + "&part=contentDetails");
        if (j.getBoolean("_success")) {
            if (j.getInt("_http") == 200) {
                updateQuota(3L);
                JSONArray a = j.getJSONArray("items");
                if (a.length() > 0) {
                    JSONObject i = a.getJSONObject(0);

                    JSONObject cd = i.getJSONObject("contentDetails");

                    tv.phantombot.console.debug.println(cd.getString("duration"));
                    Duration d = Duration.parse(cd.getString("duration"));

                    if (cd.getString("duration").equalsIgnoreCase("PT0S")) {
                        tv.phantombot.console.debug.println("Videos API: Live Stream Detected");
                        return new int[]{0, 123, 456, 7899};
                    }

                    tv.phantombot.console.debug.println("Videos API Success " + (int) d.toSeconds() + "TS " + (int) d.toHours() + "D " + d.toMinutesPart() + "M " + d.toSecondsPart() + "S");

                    return new int[]{(int) d.toSeconds(), (int) d.toHours(), d.toMinutesPart(), d.toSecondsPart()};
                } else {
                    tv.phantombot.console.debug.println("Videos API Fail: Length == 0");
                    return new int[]{0, 0, 0, 0};
                }
            } else if (j.getInt("_http") == 403 && !isRetry) {
                tv.phantombot.console.out.println("Detected 403, trying again in 5 seconds...");
                Mono.delay(Duration.ofSeconds(5)).block();
                return this.GetVideoLength(id, true);
            } else {
                tv.phantombot.console.debug.println("Videos API Fail: HTTP Code " + j.getInt("_http"));
                return new int[]{0, 0, 0, 0};
            }
        }
        tv.phantombot.console.debug.println("Videos API Fatal Error");

        return new int[]{0, 0, 0, 0};
    }

    public int[] GetVideoInfo(String id) throws JSONException {
        return this.GetVideoInfo(id, false);
    }

    public int[] GetVideoInfo(String id, boolean isRetry) throws JSONException {
        int licenseRetval = 0;
        int embedRetval = 0;

        JSONObject jsonObject = GetData("https://www.googleapis.com/youtube/v3/videos?id=" + id + "&key=" + apikey + "&part=status");

        if (jsonObject.getBoolean("_success")) {
            if (jsonObject.getInt("_http") == 200) {
                updateQuota(3L);
                JSONArray items = jsonObject.getJSONArray("items");
                if (items.length() > 0) {
                    JSONObject item = items.getJSONObject(0);
                    JSONObject status = item.getJSONObject("status");

                    String license = status.getString("license");
                    boolean embeddable = status.getBoolean("embeddable");

                    licenseRetval = license.equals("creativeCommon") ? 1 : 0;
                    embedRetval = embeddable == true ? 1 : 0;

                    tv.phantombot.console.debug.println("Videos API Success");
                } else {
                    tv.phantombot.console.debug.println("Videos API Fail: Length == 0");
                }
            } else if (jsonObject.getInt("_http") == 403 && !isRetry) {
                tv.phantombot.console.out.println("Detected 403, trying again in 5 seconds...");
                Mono.delay(Duration.ofSeconds(5)).block();
                return this.GetVideoInfo(id, true);
            } else {
                tv.phantombot.console.debug.println("Videos API Fail: HTTP Code " + jsonObject.getInt("_http"));
            }
        } else {
            tv.phantombot.console.debug.println("Videos API Fatal Error");
        }

        return new int[]{licenseRetval, embedRetval};
    }

    private void updateQuota(long quota) {
        long storedQuota = getDBLong("quotaPoints", 0L);
        String storedDate = getDBString("quotaDate", "01-01-2000");

        String currentDate = LocalDate.now(ZoneId.of("America/Los_Angeles")).format(DateTimeFormatter.ofPattern("dd-MM-yyyy"));

        if (!currentDate.equals(storedDate)) {
            tv.phantombot.console.debug.println("Date Change Detected: " + storedDate + " -> " + currentDate);
            tv.phantombot.console.debug.println("Resetting Quota. New Quota: " + quota);
            updateDBString("quotaDate", currentDate);
            updateDBLong("quotaPoints", quota);
        } else {
            tv.phantombot.console.debug.println("Updating Quota. New Quota: " + (quota + storedQuota));
            updateDBLong("quotaPoints", quota + storedQuota);
        }
    }

    /*
     * Checks the database for data and returns a long.
     *
     * @param   String   Database key to inspect.
     * @return  long     defaultVal if no value in database else value from database.
     */
    private long getDBLong(String dbKey, long defaultVal) {
        String dbData = this.phantomBotProvider.getObject().getDataStore().GetString("youtubePlayer", "", dbKey);
        if (dbData == null) {
            return defaultVal;
        }
        return Long.parseLong(dbData);
    }

    /*
     * Checks the database for data and returns a String.
     *
     * @param   String   Database key to inspect.
     * @return  String   defaultVal is no value in database else value from database.
     */
    private String getDBString(String dbKey, String defaultVal) {
        String dbData = this.phantomBotProvider.getObject().getDataStore().GetString("youtubePlayer", "", dbKey);
        if (dbData == null) {
            return defaultVal;
        }
        return dbData;
    }

    /*
     * Places a long into the database.
     *
     * @param  String  Database key to insert into.
     * @param  long    Value to update into the database.
     */
    private void updateDBLong(String dbKey, long dbValue) {
        this.phantomBotProvider.getObject().getDataStore().SetString("youtubePlayer", "", dbKey, Long.toString(dbValue));
    }

    /*
     * Places a string into the database.
     *
     * @param  String  Database key to insert into.
     * @param  String  Value to update into the database.
     */
    private void updateDBString(String dbKey, String dbValue) {
        this.phantomBotProvider.getObject().getDataStore().SetString("youtubePlayer", "", dbKey, dbValue);
    }

}
