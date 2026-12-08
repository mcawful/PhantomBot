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
import org.json.JSONStringer;

import tv.phantombot.web.panel.user.PanelUser;
import tv.phantombot.web.server.WsSession;

/**
 * A request received on the panel socket
 *
 * @param session the connection it came on; {@code null} when the bot makes the request itself, and the reply then goes to every
 * connection
 * @param frame the request
 * @param user the panel user signed in on the connection; {@code null} for a connection signed in with a token or for the bot
 *
 * @author mcawful
 */
public record PanelRequest(WsSession session, JSONObject frame, PanelUser user) {

    /**
     * Returns a text field of the request, or an empty text if it is missing
     *
     * @param key the field
     * @return the value
     */
    public String id(String key) {
        return this.frame.has(key) ? this.frame.getString(key) : "";
    }

    /**
     * Returns the panel section the browser named in the request, or an empty text
     *
     * @return the section
     */
    public String section() {
        return this.id("section");
    }

    /**
     * Sends text to the connection the request came on
     *
     * @param text the text
     */
    public void send(String text) {
        this.session.send(text);
    }

    /**
     * Sends a reply that only holds the request's id
     *
     * @param uniqueID the id
     */
    public void ack(String uniqueID) {
        this.send(new JSONStringer().object().key("query_id").value(uniqueID).endObject().toString());
    }

    /**
     * Describes the request without the frame, which can hold passwords and secret values
     *
     * @return the description
     */
    @Override
    public String toString() {
        return "PanelRequest[user=" + (this.user == null ? null : this.user.getUsername()) + "]";
    }
}
