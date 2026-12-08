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
package tv.phantombot.web.panel.actions;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONStringer;
import org.springframework.stereotype.Component;

import tv.phantombot.datastore.KeyValue;
import tv.phantombot.web.data.DatabaseQueryService;
import tv.phantombot.web.panel.PanelAccess;
import tv.phantombot.web.panel.PanelBroadcaster;

/**
 * Reads the database for the panel: {@code dbquery}, {@code dbkeys}, {@code dbkeyslist}, {@code dbkeysbyorder},
 * {@code dbvaluesbyorder} and {@code dbkeyssearch}. These are the requests a connection signed in with the read-only token may make;
 * the tables it may read are limited by {@link DatabaseQueryService#refusesReadOnly}
 *
 * @author mcawful
 */
@Component
public class DatabaseQueryActions {

    private final DatabaseQueryService database;
    private final PanelAccess access;
    private final PanelBroadcaster broadcaster;

    /**
     * Constructor
     *
     * @param database the database reads
     * @param access the permission checks
     * @param broadcaster sends the permission notification and the replies to bot requests
     */
    public DatabaseQueryActions(DatabaseQueryService database, PanelAccess access, PanelBroadcaster broadcaster) {
        this.database = database;
        this.access = access;
        this.broadcaster = broadcaster;
    }

    /**
     * Checks that a table may be read on the request's connection. A table the connection may not see is skipped without a reply, and a
     * table the user may not read gets the permission notification
     *
     * @param request the request
     * @param table the table
     * @return {@code true} if it may be read
     */
    private boolean canRead(PanelRequest request, String table) {
        if (request.session() != null && this.database.refusesReadOnly(request.session(), table)) {
            return false;
        }

        if (this.database.isBlocked(table)) {
            return false;
        }

        if (!this.access.table(request.user(), table, false)) {
            this.broadcaster.denied(request.session());
            return false;
        }

        return true;
    }

    /**
     * Starts a reply holding an array of rows
     *
     * @param request the request
     * @param idKey the field holding the request's id
     * @return the reply, with the array open
     */
    private static JSONStringer rows(PanelRequest request, String idKey) {
        JSONStringer jsonObject = new JSONStringer();
        jsonObject.object().key("query_id").value(request.id(idKey)).key("results").array();
        return jsonObject;
    }

    /**
     * Ends a reply holding an array of rows and sends it
     *
     * @param request the request
     * @param jsonObject the reply
     */
    private static void send(PanelRequest request, JSONStringer jsonObject) {
        jsonObject.endArray().endObject();
        request.send(jsonObject.toString());
    }

    /**
     * Sends one value ({@code dbquery})
     *
     * @param request the request
     */
    public void query(PanelRequest request) {
        if (!this.database.isAvailable()) {
            return;
        }

        JSONObject query = request.frame().getJSONObject("query");
        String table = query.getString("table");
        String key = query.getString("key");
        String uniqueID = request.id("dbquery");

        if (!this.canRead(request, table)) {
            return;
        }

        String value = this.database.get(table, "", key);

        JSONStringer jsonObject = new JSONStringer();
        jsonObject.object().key("query_id").value(uniqueID).key("results").object();
        jsonObject.key("table").value(table).key(key).value(value).key("value").value(value).endObject().endObject();
        request.send(jsonObject.toString());
    }

    /**
     * Sends every key and value of a table ({@code dbkeys}). A request from the bot itself, with no connection, is answered on every
     * connection
     *
     * @param request the request
     */
    public void keys(PanelRequest request) {
        if (!this.database.isAvailable()) {
            return;
        }

        String table = request.frame().getJSONObject("query").getString("table");

        if (!this.canRead(request, table)) {
            return;
        }

        JSONStringer jsonObject = rows(request, "dbkeys");
        for (KeyValue row : this.database.keyValues(table, "")) {
            jsonObject.object().key("table").value(table).key("key").value(row.getKey()).key("value").value(row.getValue()).endObject();
        }
        jsonObject.endArray().endObject();

        if (request.session() == null) {
            this.broadcaster.toAll(jsonObject.toString());
        } else {
            request.send(jsonObject.toString());
        }
    }

    /**
     * Sends every key and value of several tables ({@code dbkeyslist}). Tables the connection may not see are left out; a table the user
     * may not read stops the request with the permission notification
     *
     * @param request the request
     */
    public void keysList(PanelRequest request) {
        if (!this.database.isAvailable()) {
            return;
        }

        JSONArray jsonArray = request.frame().getJSONArray("query");
        if (jsonArray.length() == 0) {
            return;
        }

        JSONStringer jsonObject = rows(request, "dbkeyslist");
        for (int i = 0; i < jsonArray.length(); i++) {
            if (jsonArray.getJSONObject(i).has("table")) {
                String table = jsonArray.getJSONObject(i).getString("table");

                if (this.database.refusesReadOnly(request.session(), table) || this.database.isBlocked(table)) {
                    continue;
                }

                if (!this.access.table(request.user(), table, false)) {
                    this.broadcaster.denied(request.session());
                    return;
                }

                this.database.writeTableRows(jsonObject, table, this.database.keys(table, ""));
            }
        }
        send(request, jsonObject);
    }

    /**
     * Sends a page of a table ordered by key ({@code dbkeysbyorder})
     *
     * @param request the request
     */
    public void keysByOrder(PanelRequest request) {
        if (!this.database.isAvailable()) {
            return;
        }

        JSONObject query = request.frame().getJSONObject("query");
        String table = query.getString("table");
        String limit = query.getString("limit");
        String offset = query.getString("offset");
        String order = query.getString("order");

        if (!this.canRead(request, table)) {
            return;
        }

        JSONStringer jsonObject = rows(request, "dbkeysbyorder");
        this.database.writeTableRows(jsonObject, table, this.database.keysByOrder(table, "", order, limit, offset));
        send(request, jsonObject);
    }

    /**
     * Sends a page of a table ordered by value ({@code dbvaluesbyorder})
     *
     * @param request the request
     */
    public void valuesByOrder(PanelRequest request) {
        if (!this.database.isAvailable()) {
            return;
        }

        JSONObject query = request.frame().getJSONObject("query");
        String table = query.getString("table");
        String limit = query.getString("limit");
        String offset = query.getString("offset");
        String order = query.getString("order");
        String isNumber = query.getString("number");

        if (!this.canRead(request, table)) {
            return;
        }

        JSONStringer jsonObject = rows(request, "dbvaluesbyorder");
        this.database.writeTableRows(jsonObject, table, this.database.keysByValueOrder(table, "", order, limit, offset, isNumber.equals("true")));
        send(request, jsonObject);
    }

    /**
     * Sends a page of the keys of a table that match a search ({@code dbkeyssearch})
     *
     * @param request the request
     */
    public void keysSearch(PanelRequest request) {
        if (!this.database.isAvailable()) {
            return;
        }

        JSONObject query = request.frame().getJSONObject("query");
        String table = query.getString("table");
        String key = query.getString("key");
        String limit = query.getString("limit");
        String offset = query.getString("offset");
        String order = query.getString("order");

        if (!this.canRead(request, table)) {
            return;
        }

        JSONStringer jsonObject = rows(request, "dbkeyssearch");
        this.database.writeTableRows(jsonObject, table, this.database.keysLike(table, "", key, order, limit, offset));
        send(request, jsonObject);
    }
}
