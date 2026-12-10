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

import tv.phantombot.event.webpanel.websocket.WebPanelSocketUpdateEvent;

/**
 * Java code that answers the panel's {@code socket_event} requests sent to one script name
 * <p>
 * {@link tv.phantombot.web.panel.actions.ScriptEventAction} runs the endpoint whose name matches exactly on the shared thread pool once
 * the request passed the permission check (the restart check, {@code restart-bot-check} to {@code RestartRunner}, needs none), and
 * still posts the {@link WebPanelSocketUpdateEvent} for the scripts
 *
 * @author mcawful
 */
public interface PanelScriptEndpoint {

    /**
     * The script name the panel sends these requests to
     *
     * @return the script name
     */
    String script();

    /**
     * Answers a request
     *
     * @param event the request
     */
    void handle(WebPanelSocketUpdateEvent event);
}
