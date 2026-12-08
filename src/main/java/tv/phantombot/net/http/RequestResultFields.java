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
package tv.phantombot.net.http;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Adds the fields that describe a request to the JSON objects the API classes return to scripts
 * ({@code _success}, {@code _type}, {@code _post}, {@code _url}, {@code _http}, {@code _exception} and
 * {@code _exceptionMessage})
 *
 * @author mcawful
 */
public final class RequestResultFields {

    private RequestResultFields() {
    }

    /**
     * Adds the request fields to a result
     *
     * @param obj the result to add the fields to
     * @param isSuccess whether the request succeeded
     * @param requestType the HTTP method
     * @param data the request body
     * @param url the URL or endpoint of the request
     * @param responseCode the HTTP status, or {@code 0} if there was no response
     * @param exception the name of the exception, if there was one
     * @param exceptionMessage the message of the exception, if there was one
     * @throws JSONException if a field cannot be added
     */
    public static void put(JSONObject obj, boolean isSuccess, String requestType, String data, String url, int responseCode,
            String exception, String exceptionMessage) throws JSONException {
        obj.put("_success", isSuccess);
        obj.put("_type", requestType);
        obj.put("_post", data);
        obj.put("_url", url);
        obj.put("_http", responseCode);
        obj.put("_exception", exception);
        obj.put("_exceptionMessage", exceptionMessage);
    }
}
