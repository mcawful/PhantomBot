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
package tv.phantombot.console;

import java.util.Comparator;
import java.util.List;

import tv.phantombot.config.CaselessProperties;

/**
 * Filters log data
 */
public class LogFilter {
    /**
     * The properties whose values are masked in log messages
     */
    private static final List<String> SECRET_PROPERTIES = List.of(
            "oauth", "apioauth", "appoauth", "apptoken",
            "refresh", "apirefresh",
            "webauth", "webauthro", "ytauth", "ytauthro",
            "panelpassword", "clientid", "clientsecret", "discord_token", "youtubekey",
            "httpspassword", "mysqlpass",
            "streamlabskey", "twitchalertskey", "streamelementsjwt", "tipeeestreamkey",
            "bluesky_apppassword"
    );
    /**
     * Values shorter than this are not masked, so that a short value does not hide ordinary words in the logs
     */
    private static final int MIN_LENGTH = 6;
    private static final String OAUTH_PREFIX = "oauth:";

    private LogFilter(){}

    /**
     * Masks every configured secret found in a log message with {@code ***}
     * <p>
     * A token stored with the {@code oauth:} prefix is also masked without it. Longer values are masked first,
     * so that a secret containing another is masked whole
     *
     * @param message the log message
     * @return the message with the secrets masked
     */
    public static String filter(String message) {
        CaselessProperties properties = CaselessProperties.instance();
        if (message == null || properties == null) {
            return message;
        }

        List<String> secrets = SECRET_PROPERTIES.stream()
                .map(key -> properties.getProperty(key, ""))
                .flatMap(value -> value.startsWith(OAUTH_PREFIX) ? List.of(value, value.substring(OAUTH_PREFIX.length())).stream()
                        : List.of(value).stream())
                .filter(value -> value.strip().length() >= MIN_LENGTH)
                .distinct()
                .sorted(Comparator.comparingInt(String::length).reversed())
                .toList();

        for (String secret : secrets) {
            message = message.replace(secret, "***");
        }

        return message;
    }
}
