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
package tv.phantombot.web.setup;

import java.util.Set;

import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONStringer;
import org.springframework.stereotype.Component;

import tv.phantombot.config.CaselessProperties;
import tv.phantombot.config.CaselessProperties.Transaction;

/**
 * Reads and changes the bot's properties for the Bot Setup page, which never shows a secret
 *
 * @author gmt2001
 * @author mcawful
 */
@Component
public class BotPropertiesService {

    /**
     * The properties that hold secrets, besides those named like one
     */
    private static final Set<String> SECRET_PROPERTIES = Set.of(
            "oauth", "apioauth", "appoauth", "apptoken",
            "refresh", "apirefresh",
            "webauth", "webauthro", "ytauth", "ytauthro",
            "panelpassword", "clientsecret", "discord_token", "youtubekey",
            "httpspassword", "mysqlpass",
            "streamlabskey", "twitchalertskey", "streamelementsjwt", "tipeeestreamkey",
            "bluesky_apppassword"
    );
    /**
     * The bot's properties
     */
    private final CaselessProperties caselessProperties;

    /**
     * Constructor
     *
     * @param caselessProperties the bot's properties
     */
    public BotPropertiesService(CaselessProperties caselessProperties) {
        this.caselessProperties = caselessProperties;
    }

    /**
     * Checks if a property holds a secret, which the Setup page does not show
     *
     * @param key The property name
     * @return {@code true} if it is a secret
     */
    static boolean isSecretProperty(String key) {
        if (key == null) {
            return false;
        }
        String lower = key.toLowerCase();
        return SECRET_PROPERTIES.contains(lower)
                || lower.endsWith("password")
                || lower.endsWith("pass")
                || lower.endsWith("secret")
                || lower.endsWith("token")
                || lower.endsWith("oauth")
                || lower.endsWith("refresh")
                || lower.endsWith("jwt");
    }

    /**
     * Writes every property that is not a secret, as keys and values of the open object
     *
     * @param js The JSON being built, with an object open
     */
    public void writeProperties(JSONStringer js) {
        this.caselessProperties.keySet().forEach(k -> {
            String key = (String) k;
            if (!isSecretProperty(key)) {
                js.key(key).value(this.caselessProperties.getProperty(key));
            }
        });
    }

    /**
     * Changes and saves the properties of a JSON object; a {@code null} value removes the property
     *
     * @param json The JSON object
     * @throws JSONException If the text is not a JSON object
     * @throws IllegalStateException If the properties could not be saved
     */
    public void update(String json) {
        Transaction t = this.caselessProperties.startTransaction(Transaction.PRIORITY_MAX);
        JSONObject jo = new JSONObject(json);
        jo.keySet().forEach(k -> t.setProperty(k, jo.isNull(k) ? (String) null : "" + jo.get(k)));
        t.commit();
    }
}
