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
package tv.phantombot.web.data;

import java.util.Arrays;

import org.json.JSONStringer;
import org.springframework.stereotype.Component;

import tv.phantombot.app.BotState;
import tv.phantombot.datastore.DataStore;
import tv.phantombot.datastore.KeyValue;
import tv.phantombot.web.security.WsSessions;
import tv.phantombot.web.server.WsSession;

/**
 * The database reads and writes of the web server: {@code /dbquery}, {@code /inistore}, and the database requests of the panel and the
 * player, with the tables they may not use
 *
 * @author mcawful
 */
@Component
public final class DatabaseQueryService {

    /**
     * Tables that are never read
     */
    private static final String[] BLOCKED_TABLES = new String[]{"commandtoken", "apisecrets"};
    /**
     * Tables that the panel never writes
     */
    private static final String[] BLOCKED_UPDATE_TABLES = new String[]{};
    /**
     * Tables that a read-only panel connection without a panel user may read
     */
    @SuppressWarnings("MismatchedReadAndWriteOfArray")
    private static final String[] READ_ONLY_TABLES = new String[]{};

    private final DataStore dataStore;

    /**
     * Constructor
     *
     * @param dataStore the {@link DataStore}
     */
    DatabaseQueryService(DataStore dataStore) {
        this.dataStore = dataStore;
    }

    /**
     * Indicates if the bot has started and the database is loaded
     *
     * @return {@code true} if the database can be used
     */
    public boolean isAvailable() {
        return BotState.isStarted();
    }

    /**
     * Indicates if a table is never read, in any letter case, with or without the datastore's {@link DataStore#PREFIX prefix}
     *
     * @param table The table name
     * @return {@code true} if the table may not be read
     */
    public boolean isBlocked(String table) {
        String name = table.regionMatches(true, 0, DataStore.PREFIX, 0, DataStore.PREFIX.length()) ? table.substring(DataStore.PREFIX.length()) : table;
        return Arrays.stream(BLOCKED_TABLES).anyMatch(t -> t.equalsIgnoreCase(name));
    }

    /**
     * Indicates if the panel may not write a table
     *
     * @param table The table name
     * @return {@code true} if the table may not be written
     */
    public boolean isUpdateBlocked(String table) {
        return Arrays.stream(BLOCKED_UPDATE_TABLES).anyMatch(t -> t.equals(table));
    }

    /**
     * Indicates if a panel connection may not read a table because it is read-only and has no panel user
     *
     * @param session The connection
     * @param table The table name
     * @return {@code true} if the read is refused
     */
    public boolean refusesReadOnly(WsSession session, String table) {
        return WsSessions.isReadOnlyWithoutUser(session) && !Arrays.stream(READ_ONLY_TABLES).anyMatch(t -> t.equals(table));
    }

    /**
     * Indicates if a table exists
     *
     * @param table The table name
     * @return {@code true} if it exists
     */
    public boolean exists(String table) {
        return this.dataStore.FileExists(table);
    }

    /**
     * Indicates if a key exists
     *
     * @param table The table name
     * @param section The section; {@code ""} for none
     * @param key The key
     * @return {@code true} if it exists
     */
    public boolean hasKey(String table, String section, String key) {
        return this.dataStore.HasKey(table, section, key);
    }

    /**
     * Gets a value
     *
     * @param table The table name
     * @param section The section; {@code ""} for none
     * @param key The key
     * @return The value; {@code null} if the key does not exist
     */
    public String get(String table, String section, String key) {
        return this.dataStore.GetString(table, section, key);
    }

    /**
     * Gets the keys of a table
     *
     * @param table The table name
     * @param section The section; {@code ""} for none
     * @return The keys
     */
    public String[] keys(String table, String section) {
        return this.dataStore.GetKeyList(table, section);
    }

    /**
     * Gets the keys and values of a table
     *
     * @param table The table name
     * @param section The section; {@code ""} for none
     * @return The rows
     */
    public KeyValue[] keyValues(String table, String section) {
        return this.dataStore.GetKeyValueList(table, section);
    }

    /**
     * Gets keys sorted by key
     *
     * @param table The table name
     * @param section The section; {@code ""} for none
     * @param order {@code ASC} or {@code DESC}
     * @param limit The most keys to return
     * @param offset The number of keys to skip
     * @return The keys
     */
    public String[] keysByOrder(String table, String section, String order, String limit, String offset) {
        return this.dataStore.GetKeysByOrder(table, section, order, limit, offset);
    }

    /**
     * Gets keys sorted by value
     *
     * @param table The table name
     * @param section The section; {@code ""} for none
     * @param order {@code ASC} or {@code DESC}
     * @param limit The most keys to return
     * @param offset The number of keys to skip
     * @param number {@code true} to sort the values as numbers, {@code false} as text
     * @return The keys
     */
    public String[] keysByValueOrder(String table, String section, String order, String limit, String offset, boolean number) {
        return number ? this.dataStore.GetKeysByNumberOrderValue(table, section, order, limit, offset)
                : this.dataStore.GetKeysByOrderValue(table, section, order, limit, offset);
    }

    /**
     * Gets the keys that match a search, sorted by key
     *
     * @param table The table name
     * @param section The section; {@code ""} for none
     * @param search The text the keys contain
     * @param order {@code ASC} or {@code DESC}
     * @param limit The most keys to return
     * @param offset The number of keys to skip
     * @return The keys
     */
    public String[] keysLike(String table, String section, String search, String order, String limit, String offset) {
        return this.dataStore.GetKeysByLikeKeysOrder(table, section, search, order, limit, offset);
    }

    /**
     * Sets a value
     *
     * @param table The table name
     * @param key The key
     * @param value The value
     */
    public void set(String table, String key, String value) {
        this.dataStore.set(table, key, value);
    }

    /**
     * Adds to a number
     *
     * @param table The table name
     * @param key The key
     * @param amount The amount to add
     */
    public void incr(String table, String key, int amount) {
        this.dataStore.incr(table, key, amount);
    }

    /**
     * Subtracts from a number
     *
     * @param table The table name
     * @param key The key
     * @param amount The amount to subtract
     */
    public void decr(String table, String key, int amount) {
        this.dataStore.decr(table, key, amount);
    }

    /**
     * Removes a key
     *
     * @param table The table name
     * @param key The key
     */
    public void del(String table, String key) {
        this.dataStore.del(table, key);
    }

    /**
     * Writes a table as INI text: each section as {@code [section]} after a blank line, then a line {@code key=value} for each key, every
     * line preceded by a line break
     *
     * @param table The table name
     * @return The text
     */
    public String iniText(String table) {
        String[] sections = this.dataStore.GetCategoryList(table);
        String outputString = "";

        for (String section : sections) {
            if (section != null && !section.equals("")) {
                outputString += "\r\n\r\n[" + section + "]";
            }

            String[] keys = this.dataStore.GetKeyList(table, section);

            for (String key : keys) {
                String value = this.dataStore.GetString(table, section, key);
                outputString += "\r\n" + key + "=" + value;
            }
        }

        return outputString;
    }

    /**
     * Writes an object {@code {"key": ..., "value": ...}} for each key, reading the values in the order of the keys
     *
     * @param json The writer, inside an array
     * @param table The table name
     * @param section The section; {@code ""} for none
     * @param keys The keys
     */
    public void writeRows(JSONStringer json, String table, String section, String[] keys) {
        for (String key : keys) {
            json.object();
            json.key("key").value(key);
            json.key("value").value(this.get(table, section, key));
            json.endObject();
        }
    }

    /**
     * Writes an object {@code {"table": ..., "key": ..., "value": ...}} for each key, reading the values in the order of the keys
     *
     * @param json The writer, inside an array
     * @param table The table name
     * @param keys The keys
     */
    public void writeTableRows(JSONStringer json, String table, String[] keys) {
        for (String key : keys) {
            String value = this.get(table, "", key);
            json.object().key("table").value(table).key("key").value(key).key("value").value(value).endObject();
        }
    }
}
