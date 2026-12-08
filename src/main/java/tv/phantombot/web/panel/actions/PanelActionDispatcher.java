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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

import org.json.JSONArray;
import org.json.JSONObject;
import org.springframework.stereotype.Component;

import tv.phantombot.app.RuntimeFlags;
import tv.phantombot.config.CaselessProperties;
import tv.phantombot.web.data.DatabaseQueryService;
import tv.phantombot.web.panel.PanelAccess;
import tv.phantombot.web.panel.PanelBroadcaster;
import tv.phantombot.web.server.WsSession;

/**
 * Passes each request received on the panel socket to its action
 * <p>
 * A request is looked up in two ordered tables. The restricted table is used only on connections not signed in with the read-only token,
 * and the first of its keys found in the request runs; then the first key of the unrestricted table found runs, so a request may run one
 * action of each table
 *
 * @author mcawful
 */
@Component
public class PanelActionDispatcher {

    private static final String PROCESSING_ERROR = "An exception was thrown while attempting to handle the request. See the core-error log for details";
    private final CaselessProperties caselessProperties;
    private final DatabaseQueryService database;
    private final PanelAccess access;
    private final PanelBroadcaster broadcaster;
    /**
     * The actions a connection signed in with the read-only token may not run, in the order they are looked up
     */
    private final Map<String, Consumer<PanelRequest>> restricted;
    /**
     * The actions every connection may run, in the order they are looked up
     */
    private final Map<String, Consumer<PanelRequest>> unrestricted;

    /**
     * Constructor
     *
     * @param caselessProperties the bot's settings, for {@code wsdebug}
     * @param database the database, to tell which tables are blocked
     * @param access the permission checks
     * @param broadcaster sends the error notifications
     * @param version the {@code version} action
     * @param remote the {@code remote} action
     * @param chat the {@code command} and {@code console_command} actions
     * @param writes the database writes
     * @param scriptEvent the {@code socket_event} action
     * @param lists the Discord and Twitch lists
     * @param userAdmin the {@code panelUser} action
     * @param ownUser the {@code panelUserRO} action
     * @param queries the database reads
     */
    public PanelActionDispatcher(CaselessProperties caselessProperties, DatabaseQueryService database, PanelAccess access,
            PanelBroadcaster broadcaster, VersionAction version, RemoteQueryAction remote, ChatCommandActions chat, DatabaseWriteActions writes,
            ScriptEventAction scriptEvent, ExternalListActions lists, PanelUserAdminAction userAdmin, OwnPanelUserAction ownUser,
            DatabaseQueryActions queries) {
        this.caselessProperties = caselessProperties;
        this.database = database;
        this.access = access;
        this.broadcaster = broadcaster;
        Map<String, Consumer<PanelRequest>> restrictedActions = new LinkedHashMap<>();
        restrictedActions.put("version", version::version);
        restrictedActions.put("remote", remote::remote);
        restrictedActions.put("command", chat::command);
        restrictedActions.put("command_sync", chat::command);
        restrictedActions.put("console_command", chat::consoleCommand);
        restrictedActions.put("dbupdate", writes::update);
        restrictedActions.put("dbincr", writes::incr);
        restrictedActions.put("dbdecr", writes::decr);
        restrictedActions.put("dbdelkey", writes::delete);
        restrictedActions.put("socket_event", scriptEvent::socketEvent);
        restrictedActions.put("discordchannellist", lists::discordChannels);
        restrictedActions.put("channelpointslist", lists::channelPoints);
        restrictedActions.put("powerupslist", lists::powerUps);
        restrictedActions.put("panelUser", userAdmin::panelUser);
        restrictedActions.put("channelpointslisttest", lists::channelPointsTest);
        restrictedActions.put("powerupslisttest", lists::powerUpsTest);
        restrictedActions.put("panelUserRO", ownUser::panelUserRO);
        this.restricted = Collections.unmodifiableMap(restrictedActions);

        Map<String, Consumer<PanelRequest>> unrestrictedActions = new LinkedHashMap<>();
        unrestrictedActions.put("dbquery", queries::query);
        unrestrictedActions.put("dbkeys", queries::keys);
        unrestrictedActions.put("dbkeyslist", queries::keysList);
        unrestrictedActions.put("dbkeysbyorder", queries::keysByOrder);
        unrestrictedActions.put("dbvaluesbyorder", queries::valuesByOrder);
        unrestrictedActions.put("dbkeyssearch", queries::keysSearch);
        this.unrestricted = Collections.unmodifiableMap(unrestrictedActions);
    }

    /**
     * Makes a request for a connection, with the panel user signed in on it
     *
     * @param session the connection; {@code null} for a request the bot makes itself
     * @param frame the request
     * @return the request
     */
    public PanelRequest request(WsSession session, JSONObject frame) {
        return new PanelRequest(session, frame, session == null ? null : this.access.user(session));
    }

    /**
     * Runs the actions of a request received on a connection
     *
     * @param session the connection
     * @param frame the request
     */
    public void dispatch(WsSession session, JSONObject frame) {
        /**
         * @botproperty wsdebug - If `true`, information about inbound WS frames for the panel are sent to the debug log. Default `false`
         * @botpropertycatsort wsdebug 200 900 Debug
         */
        if (this.caselessProperties.getPropertyAsBoolean("wsdebug", false)) {
            tv.phantombot.console.debug.println(this.debugText(frame));
        }

        PanelRequest request = this.request(session, frame);
        if (this.access.canUseRestricted(session)) {
            this.run(this.restricted, request, "error");
        }

        this.run(this.unrestricted, request, "permission");
    }

    /**
     * Runs the first action of a table whose key is in the request. An exception is logged and the connection gets a notification of the
     * given type
     *
     * @param actions the table
     * @param request the request
     * @param errorType the type of the notification sent on an exception
     */
    private void run(Map<String, Consumer<PanelRequest>> actions, PanelRequest request, String errorType) {
        try {
            for (Map.Entry<String, Consumer<PanelRequest>> action : actions.entrySet()) {
                if (request.frame().has(action.getKey())) {
                    action.getValue().accept(request);
                    return;
                }
            }
        } catch (Exception ex) {
            tv.phantombot.console.err.println("Exception processing /ws/panel frame: " + this.debugText(request.frame()), !RuntimeFlags.isDebugging());
            tv.phantombot.console.err.printStackTrace(ex);
            try {
                this.broadcaster.notify(request.session(), errorType, PROCESSING_ERROR, "Processing Error", null, null, null);
            } catch (Exception ex2) {
                tv.phantombot.console.err.printStackTrace(ex2);
            }
        }
    }

    /**
     * Returns a frame as text for the debug log, with the values of passwords, passkey fields and blocked table writes hidden
     *
     * @param jso the frame
     * @return the text to log
     */
    private String debugText(JSONObject jso) {
        JSONObject copy = new JSONObject(jso.toString());
        JSONObject changePassword = copy.optJSONObject("changePassword");
        if (changePassword != null) {
            hide(changePassword, "currentPassword");
            hide(changePassword, "newPassword");
        }
        JSONObject passkey = copy.optJSONObject("passkey");
        if (passkey != null) {
            hidePasskeyFields(passkey);
        }
        JSONObject update = copy.optJSONObject("update");
        if (update != null && this.database.isBlocked(update.optString("table"))) {
            hide(update, "value");
        }
        return copy.toString();
    }

    private static void hide(JSONObject object, String key) {
        if (object.has(key)) {
            object.put(key, "[hidden]");
        }
    }

    private static void hidePasskeyFields(Object value) {
        if (value instanceof JSONObject object) {
            for (String key : object.keySet()) {
                if (key.equals("password") || key.equals("hash")) {
                    object.put(key, "[hidden]");
                } else {
                    hidePasskeyFields(object.get(key));
                }
            }
        } else if (value instanceof JSONArray array) {
            array.forEach(PanelActionDispatcher::hidePasskeyFields);
        }
    }
}
