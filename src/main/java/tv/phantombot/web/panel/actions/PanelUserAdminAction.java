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

import tv.phantombot.web.panel.PanelAccess;
import tv.phantombot.web.panel.user.PanelResult;
import tv.phantombot.web.panel.user.PanelUserHandler;
import tv.phantombot.web.panel.user.PanelUserService;

/**
 * Answers the panel's {@code panelUser} requests, which list, add, edit and remove panel users, for users who may manage them
 *
 * @author mcawful
 */
@Component
public class PanelUserAdminAction {

    private final PanelUserService users;
    private final PanelAccess access;

    /**
     * Constructor
     *
     * @param users adds, edits and removes panel users
     * @param access the permission checks
     */
    public PanelUserAdminAction(PanelUserService users, PanelAccess access) {
        this.users = users;
        this.access = access;
    }

    /**
     * Runs one {@code panelUser} request: {@code getAll}, {@code delete}, {@code add}, {@code edit}, {@code resetPassword} or
     * {@code getPermissions}
     *
     * @param request the request
     */
    public void panelUser(PanelRequest request) {
        JSONObject jso = request.frame();
        JSONStringer jsonObject = new JSONStringer();
        jsonObject.object().key("query_id").value(request.id("panelUser")).key("results");
        if (!this.access.canManageUsers(request.user())) {
            result(jsonObject, PanelUserHandler.PanelMessage.CanNotManageError.result());
        } else if (jso.has("getAll")) {
            PanelUserHandler.getAllUsersJSONObject(jsonObject);
        } else if (jso.has("delete")) {
            result(jsonObject, this.users.delete(jso.getString("delete")));
        } else if (jso.has("add")) {
            JSONObject add = jso.getJSONObject("add");
            result(jsonObject, this.users.create(add.getString("username"), new JSONArray(add.getString("permission")), add.getBoolean("enabled"),
                    add.getBoolean("canManageUsers"), add.getBoolean("canRestartBot")));
        } else if (jso.has("edit")) {
            JSONObject edit = jso.getJSONObject("edit");
            result(jsonObject, this.users.edit(edit.getString("currentUsername"), edit.getString("newUsername"),
                    new JSONArray(edit.getString("permission")), edit.getBoolean("enabled"), edit.getBoolean("canManageUsers"),
                    edit.getBoolean("canRestartBot")));
        } else if (jso.has("resetPassword")) {
            result(jsonObject, this.users.resetPassword(jso.getString("resetPassword")));
        } else if (jso.has("getPermissions")) {
            PanelUserHandler.getPermissionsJSONObject(jsonObject);
        } else {
            result(jsonObject, PanelUserHandler.PanelMessage.Error.result());
        }
        jsonObject.endObject();
        request.send(jsonObject.toString());
    }

    /**
     * Writes a result as an object of one field
     *
     * @param jsonObject the reply
     * @param response the result
     */
    static void result(JSONStringer jsonObject, PanelResult response) {
        jsonObject.object().key(response.getJSONkey()).value(response.getMessage()).endObject();
    }
}
