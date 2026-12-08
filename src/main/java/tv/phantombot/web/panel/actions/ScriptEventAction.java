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
import org.springframework.stereotype.Component;

import tv.phantombot.event.EventBus;
import tv.phantombot.event.webpanel.websocket.WebPanelSocketUpdateEvent;
import tv.phantombot.web.panel.PanelAccess;
import tv.phantombot.web.panel.PanelBroadcaster;

/**
 * Passes the panel's {@code socket_event} requests to the scripts
 *
 * @author mcawful
 */
@Component
public class ScriptEventAction {

    private final EventBus eventBus;
    private final PanelAccess access;
    private final PanelBroadcaster broadcaster;

    /**
     * Constructor
     *
     * @param eventBus gets the {@link WebPanelSocketUpdateEvent}
     * @param access the permission checks
     * @param broadcaster sends the permission notification
     */
    public ScriptEventAction(EventBus eventBus, PanelAccess access, PanelBroadcaster broadcaster) {
        this.eventBus = eventBus;
        this.access = access;
        this.broadcaster = broadcaster;
    }

    /**
     * Posts a {@link WebPanelSocketUpdateEvent} for a script, and answers with the request's id unless the script is to reply itself
     * ({@code requiresReply})
     *
     * @param request the request
     */
    public void socketEvent(PanelRequest request) {
        JSONObject jso = request.frame();
        String script = jso.getString("script");
        JSONObject jargs = jso.getJSONObject("args");
        String arguments = jargs.isNull("arguments") ? null : jargs.get("arguments").toString();
        JSONArray jsonArray = jargs.isNull("args") ? null : jargs.getJSONArray("args");
        String uniqueID = request.id("socket_event");
        boolean requiresReply = jso.has("requiresReply") ? jso.getBoolean("requiresReply") : false;

        String[] args = new String[0];
        if (jsonArray != null && !jsonArray.isEmpty()) {
            args = new String[jsonArray.length()];
            for (int i = 0; i < jsonArray.length(); i++) {
                args[i] = jsonArray.isNull(i) ? null : jsonArray.get(i).toString();
            }
        }

        boolean restartCheck = script.equals("RestartRunner") && uniqueID.equals("restart-bot-check");
        if (!restartCheck && !this.access.script(request.user(), script, args, request.section())) {
            this.broadcaster.denied(request.session());
            return;
        }

        this.eventBus.postAsync(new WebPanelSocketUpdateEvent(uniqueID, script, arguments, args, requiresReply));
        if (!requiresReply) {
            request.ack(uniqueID);
        }
    }
}
