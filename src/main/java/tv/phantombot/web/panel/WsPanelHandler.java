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
import java.util.Objects;

import org.json.JSONException;
import org.json.JSONObject;
import org.springframework.stereotype.Component;

import tv.phantombot.event.EventBus;
import tv.phantombot.event.webpanel.websocket.WebPanelSocketConnectEvent;
import tv.phantombot.web.panel.actions.DatabaseQueryActions;
import tv.phantombot.web.panel.actions.PanelActionDispatcher;
import tv.phantombot.web.security.CredentialsService;
import tv.phantombot.web.security.PanelHandshakeAuthenticator;
import tv.phantombot.web.security.WsAuthenticationHandler;
import tv.phantombot.web.security.WsSharedRWTokenAuthenticationHandler;
import tv.phantombot.web.server.WebHandlerRegistry;
import tv.phantombot.web.server.WsFrameHandler;
import tv.phantombot.web.server.WsSession;

/**
 * The panel socket, {@code /ws/panel}, and the object scripts reach as {@code $.panelsocketserver}. The requests are run by the actions
 * in {@link tv.phantombot.web.panel.actions}
 *
 * @author gmt2001
 */
@Component
public class WsPanelHandler implements WsFrameHandler {

    private final WsAuthenticationHandler authHandler;
    /**
     * The registered handlers
     */
    private final WebHandlerRegistry registry;
    /**
     * Passes each request to its action
     */
    private final PanelActionDispatcher dispatcher;
    /**
     * The database reads, for the deprecated query methods
     */
    private final DatabaseQueryActions queries;
    /**
     * Sends the notifications and the replies to every connection
     */
    private final PanelBroadcaster broadcaster;

    /**
     * Constructor. The tokens are read from {@code credentials} on every sign-in, so a token changed on the Bot Setup page applies at once
     *
     * @param credentials the logins and tokens
     * @param eventBus the event bus, which gets a {@link WebPanelSocketConnectEvent} when a connection signs in
     * @param registry the registered handlers, which {@link #register()} adds this handler to
     * @param panelSignIn signs connections in as panel users
     * @param dispatcher passes each request to its action
     * @param queries the database reads
     * @param broadcaster sends the notifications and the replies to every connection
     */
    public WsPanelHandler(CredentialsService credentials, EventBus eventBus, WebHandlerRegistry registry, PanelHandshakeAuthenticator panelSignIn,
            PanelActionDispatcher dispatcher, DatabaseQueryActions queries, PanelBroadcaster broadcaster) {
        this.authHandler = new WsSharedRWTokenAuthenticationHandler(() -> credentials.current().webAuthRo(), () -> credentials.current().webAuth(), 10,
                () -> eventBus.postAsync(new WebPanelSocketConnectEvent()), panelSignIn);
        this.registry = registry;
        this.dispatcher = dispatcher;
        this.queries = queries;
        this.broadcaster = broadcaster;
    }

    /**
     * Registers this handler at {@code /ws/panel}
     *
     * @return this handler
     */
    @Override
    public WsFrameHandler register() {
        this.registry.registerWsHandler("/ws/panel", this);
        return this;
    }

    @Override
    public WsAuthenticationHandler getAuthHandler() {
        return authHandler;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void handleFrame(WsSession session, String text) {
        if (text != null) {
            JSONObject jso;

            try {
                jso = new JSONObject(text);
            } catch (JSONException ex) {
                tv.phantombot.console.err.logStackTrace(ex);
                return;
            }

            this.dispatcher.dispatch(session, jso);
        }
    }

    /**
     * Answers a {@code dbquery} request
     *
     * @param session the connection
     * @param jso the request
     * @deprecated Inject {@link DatabaseQueryActions} and use {@link DatabaseQueryActions#query}
     */
    @Deprecated
    public void handleDBQuery(WsSession session, JSONObject jso) {
        this.queries.query(this.dispatcher.request(session, jso));
    }

    /**
     * Answers a {@code dbkeys} request; with no connection, on every connection
     *
     * @param session the connection, or {@code null}
     * @param jso the request
     * @deprecated Inject {@link DatabaseQueryActions} and use {@link DatabaseQueryActions#keys}
     */
    @Deprecated
    public void handleDBKeysQuery(WsSession session, JSONObject jso) {
        this.queries.keys(this.dispatcher.request(session, jso));
    }

    /**
     * Answers a {@code dbkeyslist} request
     *
     * @param session the connection
     * @param jso the request
     * @deprecated Inject {@link DatabaseQueryActions} and use {@link DatabaseQueryActions#keysList}
     */
    @Deprecated
    public void handleDBKeysListQuery(WsSession session, JSONObject jso) {
        this.queries.keysList(this.dispatcher.request(session, jso));
    }

    /**
     * Answers a {@code dbkeysbyorder} request
     *
     * @param session the connection
     * @param jso the request
     * @deprecated Inject {@link DatabaseQueryActions} and use {@link DatabaseQueryActions#keysByOrder}
     */
    @Deprecated
    public void handleDBKeysByOrderQuery(WsSession session, JSONObject jso) {
        this.queries.keysByOrder(this.dispatcher.request(session, jso));
    }

    /**
     * Answers a {@code dbvaluesbyorder} request
     *
     * @param session the connection
     * @param jso the request
     * @deprecated Inject {@link DatabaseQueryActions} and use {@link DatabaseQueryActions#valuesByOrder}
     */
    @Deprecated
    public void handleDBValuesByOrderQuery(WsSession session, JSONObject jso) {
        this.queries.valuesByOrder(this.dispatcher.request(session, jso));
    }

    /**
     * Answers a {@code dbkeyssearch} request
     *
     * @param session the connection
     * @param jso the request
     * @deprecated Inject {@link DatabaseQueryActions} and use {@link DatabaseQueryActions#keysSearch}
     */
    @Deprecated
    public void handleDBKeysSearchQuery(WsSession session, JSONObject jso) {
        this.queries.keysSearch(this.dispatcher.request(session, jso));
    }

    public void sendJSONToAll(String jsonString) {
        this.broadcaster.toAll(jsonString);
    }

    public void doAudioHooksUpdate() {
        try {
            JSONObject jso = new JSONObject();
            JSONObject query = new JSONObject();
            query.put("table", "audio_hooks");
            jso.put("query", query);
            jso.put("dbkeys", "audio_hook_reload");
            this.queries.keys(this.dispatcher.request(null, jso));
        } catch (JSONException ex) {
            tv.phantombot.console.err.printStackTrace(ex);
        }
    }

    public void panelNotification(String type, String message) {
        this.panelNotification(type, message, null);
    }

    public void panelNotification(String type, String message, String title) {
        this.panelNotification(type, message, title, null);
    }

    public void panelNotification(String type, String message, String title, Integer timeout) {
        this.panelNotification(type, message, title, timeout, null);
    }

    public void panelNotification(String type, String message, String title, Integer timeout, Integer extendedTimeout) {
        this.panelNotification(type, message, title, timeout, extendedTimeout, null);
    }

    public void panelNotification(String type, String message, String title, Integer timeout, Integer extendedTimeout, Boolean progressBar) {
        this.panelNotification(null, type, message, title, timeout, extendedTimeout, progressBar);
    }

    /**
     * Sends a toastr notification to the panel
     *
     * The notification is sent to all currently authenticated users on the panel if the parameter session is {@code null}
     *
     * @param session The {@link WsSession}
     * @param type The type of notification to show. Valid values: {@code success}, {@code error}, {@code warning}, {@code info}. Invalid values are
     * treated as {@code info}
     * @param message The message content of the notification
     * @param title The title of the notification. {@code null} or empty string for no title
     * @param timeout The timeout before the notification automatically closes. {@code null} for default; {@code 0} to not close until the {@code X}
     * is clicked
     * @param extendedTimeout The timeout before the notification automatically closes, if the user hover over it with their mouse. This should be
     * longer than {@code timeout} because the timer is shared. {@code null} for default; {@code 0} to not close until the {@code X} is clicked
     * @param progressBar {@code true} to show a progress bar indicating the time remaining in {@code timeout} until the notification closes
     * automatically; {@code false} to explicitly disable the progress bar on this notification; {@code null} for default
     */
    public void panelNotification(WsSession session, String type, String message, String title, Integer timeout, Integer extendedTimeout, Boolean progressBar) {
        this.broadcaster.notify(session, type, message, title, timeout, extendedTimeout, progressBar);
    }

    /**
     * Sends an ack response to a WS query
     *
     * @param uniqueID The ID the callback is registered under, sent by the requester
     */
    public void sendAck(String uniqueID) {
        this.broadcaster.ack(uniqueID);
    }

    /**
     * Sends an object response to a WS query
     *
     * @param uniqueID The ID the callback is registered under, sent by the requester
     * @param obj A map of key/value pairs to send
     */
    public void sendObject(String uniqueID, Map<String, Object> obj) {
        this.broadcaster.object(uniqueID, obj);
    }

    /**
     * Sends an array response to a WS query
     *
     * @param uniqueID The ID the callback is registered under, sent by the requester
     * @param obj A list of values to send
     */
    public void sendArray(String uniqueID, List<Object> obj) {
        this.broadcaster.array(uniqueID, obj);
    }

    @Override
    public int hashCode() {
        return Objects.hash(authHandler);
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj)
            return true;
        if (obj == null)
            return false;
        if (getClass() != obj.getClass())
            return false;
        WsPanelHandler other = (WsPanelHandler) obj;
        return Objects.equals(authHandler, other.authHandler);
    }
}
