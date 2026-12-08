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

import org.json.JSONObject;
import org.springframework.stereotype.Component;

import tv.phantombot.web.data.DatabaseQueryService;
import tv.phantombot.web.panel.PanelAccess;
import tv.phantombot.web.panel.PanelBroadcaster;

/**
 * Writes to the database for the panel: {@code dbupdate}, {@code dbincr}, {@code dbdecr} and {@code dbdelkey}
 *
 * @author mcawful
 */
@Component
public class DatabaseWriteActions {

    private final DatabaseQueryService database;
    private final PanelAccess access;
    private final PanelBroadcaster broadcaster;

    /**
     * Constructor
     *
     * @param database the database reads and writes
     * @param access the permission checks
     * @param broadcaster sends the permission notification
     */
    public DatabaseWriteActions(DatabaseQueryService database, PanelAccess access, PanelBroadcaster broadcaster) {
        this.database = database;
        this.access = access;
        this.broadcaster = broadcaster;
    }

    /**
     * A write to one key
     */
    @FunctionalInterface
    private interface Write {
        void run(String table, String key, String value);
    }

    /**
     * Checks a write, runs it and answers with the request's id. Writes to tables no panel request may change are ignored
     *
     * @param request the request
     * @param idKey the field holding the request's id, which is also the request's name
     * @param fieldsKey the object holding the table, the key and any value
     * @param withValue {@code true} if the write takes a value
     * @param write the write
     */
    private void write(PanelRequest request, String idKey, String fieldsKey, boolean withValue, Write write) {
        if (!this.database.isAvailable()) {
            return;
        }

        JSONObject fields = request.frame().getJSONObject(fieldsKey);
        String table = fields.getString("table");
        String key = fields.getString("key");
        String value = withValue ? fields.getString("value") : null;
        String uniqueID = request.id(idKey);

        if (this.database.isUpdateBlocked(table)) {
            return;
        }

        if (!this.access.table(request.user(), table, true)) {
            this.broadcaster.denied(request.session());
            return;
        }

        write.run(table, key, value);
        request.ack(uniqueID);
    }

    /**
     * Sets a value ({@code dbupdate})
     *
     * @param request the request
     */
    public void update(PanelRequest request) {
        this.write(request, "dbupdate", "update", true, this.database::set);
    }

    /**
     * Adds to a number ({@code dbincr})
     *
     * @param request the request
     */
    public void incr(PanelRequest request) {
        this.write(request, "dbincr", "incr", true, (table, key, value) -> this.database.incr(table, key, Integer.parseInt(value)));
    }

    /**
     * Takes from a number ({@code dbdecr})
     *
     * @param request the request
     */
    public void decr(PanelRequest request) {
        this.write(request, "dbdecr", "decr", true, (table, key, value) -> this.database.decr(table, key, Integer.parseInt(value)));
    }

    /**
     * Removes a key ({@code dbdelkey})
     *
     * @param request the request
     */
    public void delete(PanelRequest request) {
        this.write(request, "dbdelkey", "delkey", false, (table, key, value) -> this.database.del(table, key));
    }
}
