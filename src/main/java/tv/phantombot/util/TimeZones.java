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
package tv.phantombot.util;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.Map;

import tv.phantombot.config.CaselessProperties;

/**
 * The time zone of the timestamps in the logs and the console, from {@code logtimezone}
 *
 * @author mcawful
 */
public final class TimeZones {

    private TimeZones() {
    }

    /**
     * Returns the name of the time zone
     *
     * @return the {@code logtimezone} setting; {@code GMT} if it is not set
     */
    public static String name() {
        /**
         * @botproperty logtimezone - The timezone for timestamps in the log. Must be a valid IANA Time Zone Database name. Default `GMT`
         * @botpropertycatsort logtimezone 60 50 Misc
         */
        String tz = CaselessProperties.instance().getProperty("logtimezone", "GMT");

        if (tz == null || tz.isBlank()) {
            return "GMT";
        }

        return tz;
    }

    /**
     * Returns the time zone
     *
     * @return the time zone; the system's if {@code logtimezone} is not a valid name
     */
    public static ZoneId zoneId() {
        try {
            ZoneId zoneId = ZoneId.of(name());

            if (zoneId == null) {
                return ZoneId.systemDefault();
            }

            return zoneId;
        } catch (DateTimeException ex) {
            tv.phantombot.console.err.printStackTrace(ex, Map.of("_____report", false));
            tv.phantombot.console.err.println("Invalid TimeZone. Please make sure your TimeZone ID is formatted according to the 'TZ identifier' column on this Wikipedia page: https://en.wikipedia.org/wiki/List_of_tz_database_time_zones");
            return ZoneId.systemDefault();
        }
    }
}
