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
package tv.phantombot.web.panel;

import java.util.List;
import java.util.Map;

import org.json.JSONStringer;
import org.springframework.stereotype.Component;

import tv.phantombot.web.panel.user.PanelUserHandler;
import tv.phantombot.web.server.WsSession;
import tv.phantombot.web.server.WsSessionRegistry;

/**
 * Sends the panel socket's notifications and the replies that go to every panel connection
 *
 * @author mcawful
 */
@Component
public class PanelBroadcaster {

    private static final String PATH = "/ws/panel";
    /**
     * The open WebSocket connections
     */
    private final WsSessionRegistry wsSessions;

    /**
     * Constructor
     *
     * @param wsSessions the open WebSocket connections
     */
    public PanelBroadcaster(WsSessionRegistry wsSessions) {
        this.wsSessions = wsSessions;
    }

    /**
     * Sends text to every panel connection that is not signed in with the read-only token
     *
     * @param text the text
     */
    public void toAll(String text) {
        try {
            this.wsSessions.broadcast(PATH, text);
        } catch (Exception ex) {
            tv.phantombot.console.err.printStackTrace(ex);
        }
    }

    /**
     * Sends a toastr notification to one connection, or to every panel connection that is not signed in with the read-only token
     *
     * @param session the connection, or {@code null} for all
     * @param type the type of notification: {@code success}, {@code error}, {@code warning} or {@code info}; other values show as
     * {@code info}
     * @param message the message
     * @param title the title; {@code null} or empty for none
     * @param timeout the time before it closes; {@code null} for the default, {@code 0} to close only when the {@code X} is clicked
     * @param extendedTimeout the time before it closes while the mouse is over it; {@code null} for the default, {@code 0} to close only
     * when the {@code X} is clicked
     * @param progressBar {@code true} to show the time left as a bar, {@code false} to hide it, {@code null} for the default
     */
    public void notify(WsSession session, String type, String message, String title, Integer timeout, Integer extendedTimeout, Boolean progressBar) {
        JSONStringer jsonObject = new JSONStringer();
        jsonObject.object().key("query_id").value("notification").key("results").object()
                .key("type").value(type)
                .key("message").value(message)
                .key("title").value(title)
                .key("timeout").value(timeout)
                .key("extendedTimeout").value(extendedTimeout)
                .key("progressBar").value(progressBar)
                .endObject().endObject();
        if (session != null) {
            session.send(jsonObject.toString());
        } else {
            this.wsSessions.broadcast(PATH, jsonObject.toString());
        }
    }

    /**
     * Tells a connection it may not make a request
     *
     * @param session the connection
     */
    public void denied(WsSession session) {
        this.notify(session, "permission", PanelUserHandler.PanelMessage.InsufficientPermissions.getMessage(), "Permissions error", null, null, null);
    }

    /**
     * Sends an acknowledgment of a request to every panel connection
     *
     * @param uniqueID the ID the panel registered its callback under
     */
    public void ack(String uniqueID) {
        JSONStringer jsonObject = new JSONStringer();
        jsonObject.object().key("query_id").value(uniqueID).endObject();
        this.wsSessions.broadcast(PATH, jsonObject.toString());
    }

    /**
     * Sends an object reply to every panel connection
     *
     * @param uniqueID the ID the panel registered its callback under
     * @param obj the keys and values to send
     */
    public void object(String uniqueID, Map<String, Object> obj) {
        JSONStringer jsonObject = new JSONStringer();
        jsonObject.object().key("query_id").value(uniqueID);
        jsonObject.key("results").object();
        obj.forEach((k, v) -> {
            jsonObject.key(k).value(v);
        });
        jsonObject.endObject().endObject();
        this.wsSessions.broadcast(PATH, jsonObject.toString());
    }

    /**
     * Sends an array reply to every panel connection
     *
     * @param uniqueID the ID the panel registered its callback under
     * @param obj the values to send
     */
    public void array(String uniqueID, List<Object> obj) {
        JSONStringer jsonObject = new JSONStringer();
        jsonObject.object().key("query_id").value(uniqueID);
        jsonObject.key("results").object();
        jsonObject.key("data").array();
        obj.forEach(jsonObject::value);
        jsonObject.endArray();
        jsonObject.endObject().endObject();
        this.wsSessions.broadcast(PATH, jsonObject.toString());
    }
}
