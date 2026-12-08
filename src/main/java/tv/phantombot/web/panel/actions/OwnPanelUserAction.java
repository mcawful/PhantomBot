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

import static tv.phantombot.web.panel.actions.PanelUserAdminAction.result;

import io.netty.handler.codec.http.websocketx.WebSocketCloseStatus;
import org.json.JSONObject;
import org.json.JSONStringer;
import org.springframework.stereotype.Component;

import tv.phantombot.web.panel.user.PanelPermissionService;
import tv.phantombot.web.panel.user.PanelUser;
import tv.phantombot.web.panel.user.PanelUserHandler;
import tv.phantombot.web.panel.user.PanelUserService;
import tv.phantombot.web.passkeys.PasskeyWsActions;

/**
 * Answers the panel's {@code panelUserRO} requests, which a signed-in panel user makes about their own account: their details, a new
 * password, the permission levels, the panel sections and their passkeys
 *
 * @author mcawful
 */
@Component
public class OwnPanelUserAction {

    private final PanelUserService users;
    private final PanelPermissionService permissions;
    private final PasskeyWsActions passkeys;

    /**
     * Constructor
     *
     * @param users changes passwords
     * @param permissions lists the panel sections
     * @param passkeys handles the passkey requests
     */
    public OwnPanelUserAction(PanelUserService users, PanelPermissionService permissions, PasskeyWsActions passkeys) {
        this.users = users;
        this.permissions = permissions;
        this.passkeys = passkeys;
    }

    /**
     * Runs one {@code panelUserRO} request: {@code get}, {@code changePassword}, {@code permission}, {@code sections} or
     * {@code passkey}. A connection with no panel user is closed
     *
     * @param request the request
     */
    public void panelUserRO(PanelRequest request) {
        PanelUser user = request.user();

        if (user == null) {
            request.session().close(WebSocketCloseStatus.POLICY_VIOLATION);
            return;
        }

        JSONObject jso = request.frame();
        JSONStringer jsonObject = new JSONStringer();
        jsonObject.object().key("query_id").value(request.id("panelUserRO")).key("results");
        if (jso.has("get")) {
            String username = jso.getString("get");
            if (!user.canManageUsers() && !user.getUsername().equalsIgnoreCase(username)) {
                result(jsonObject, PanelUserHandler.PanelMessage.CanNotManageError.result());
            } else {
                PanelUserHandler.getUserJSONObject(username, jsonObject);
            }
        } else if (jso.has("changePassword")) {
            JSONObject changePassword = jso.getJSONObject("changePassword");
            String username = changePassword.getString("username");

            if (!user.getUsername().equalsIgnoreCase(username)) {
                result(jsonObject, PanelUserHandler.PanelMessage.CanNotManageError.result());
            } else {
                result(jsonObject, this.users.changePassword(username, changePassword.getString("currentPassword"),
                        changePassword.getString("newPassword")));
            }
        } else if (jso.has("permission")) {
            PanelUserHandler.getPermissionsJSONObject(jsonObject);
        } else if (jso.has("sections")) {
            jsonObject.array();
            this.permissions.sections().forEach(jsonObject::value);
            jsonObject.endArray();
        } else if (jso.has("passkey")) {
            this.passkeys.handle(request.session(), user, jso.getJSONObject("passkey"), jsonObject);
        } else {
            result(jsonObject, PanelUserHandler.PanelMessage.Error.result());
        }
        jsonObject.endObject();
        request.send(jsonObject.toString());
    }
}
