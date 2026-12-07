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

import io.netty.handler.codec.http.websocketx.WebSocketCloseStatus;
import tv.phantombot.web.security.CredentialsService;
import tv.phantombot.web.security.WsAuthenticationHandler;
import tv.phantombot.web.security.WsNoAuthenticationHandler;
import tv.phantombot.web.server.WebHandlerRegistry;
import tv.phantombot.web.server.WsFrameHandler;
import tv.phantombot.web.server.WsSession;

import java.util.Objects;

import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONStringer;
import org.springframework.stereotype.Component;
import tv.phantombot.PhantomBot;
import tv.phantombot.RepoVersion;
import tv.phantombot.app.PhantomBotApplication;
import tv.phantombot.web.panel.user.PanelUserHandler;

/**
 *
 * @author gmt2001
 */
@Component
public class WsPanelRemoteLoginHandler implements WsFrameHandler {

    private final WsAuthenticationHandler authHandler = WsNoAuthenticationHandler.instance();

    /**
     * The registered handlers
     */
    private final WebHandlerRegistry registry;

    /**
     * Constructor
     *
     * @param registry the registered handlers, which {@link #register()} adds this handler to
     */
    public WsPanelRemoteLoginHandler(WebHandlerRegistry registry) {
        this.registry = registry;
    }

    /**
     * Registers this handler at {@code /ws/panel/login}
     *
     * @return this handler
     */
    @Override
    public WsFrameHandler register() {
        this.registry.registerWsHandler("/ws/panel/login", this);
        return this;
    }

    @Override
    public WsAuthenticationHandler getAuthHandler() {
        return this.authHandler;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void handleFrame(WsSession session, String text) {
        JSONStringer jsonObject = new JSONStringer();
        boolean isError = false;
        if (text != null) {
            JSONObject jso;

            try {
                jso = new JSONObject(text);
            } catch (JSONException ex) {
                jsonObject.object().key("errors").array().object()
                        .key("status").value("500")
                        .key("title").value("Internal Server Error")
                        .key("detail").value("Unable to parse frame as JSON object")
                        .endObject().endArray().endObject();

                session.send(jsonObject.toString());
                session.close(WebSocketCloseStatus.INTERNAL_SERVER_ERROR);
                tv.phantombot.console.err.logStackTrace(ex);
                return;
            }

            if (jso.has("remote") && jso.getString("query").equals("login")) {
                jsonObject.object();
                if (jso.getJSONObject("params").getString("type").equalsIgnoreCase("AuthRO")) {
                    jsonObject.key("authtoken").value(PhantomBotApplication.getBean(CredentialsService.class).current().webAuthRo()).key("authtype").value("read");
                } else if (PanelUserHandler.checkLogin(jso.getJSONObject("params").getString("user"), jso.getJSONObject("params").getString("pass"))) {
                    jsonObject.key("authtoken").value(PanelUserHandler.getUserAuthToken(jso.getJSONObject("params").getString("user")));
                } else if (jso.getJSONObject("params").getString("user").equals("broadcaster")
                        && PhantomBotApplication.getBean(CredentialsService.class).isBroadcasterTokenDigest(jso.getJSONObject("params").getString("pass"))) {
                    jsonObject.key("authtoken").value(jso.getJSONObject("params").getString("pass")).key("authtype").value("oauth/broadcaster");
                } else if (jso.getJSONObject("params").getString("user").equalsIgnoreCase("token")
                        && PhantomBotApplication.getBean(CredentialsService.class).setupTokenLogin().isAuthorized(jso.getJSONObject("params").getString("user"), jso.getJSONObject("params").getString("pass"))) {
                    jsonObject.key("authtoken").value("").key("authtype").value("setup/token");
                } else {
                    jsonObject.key("errors").array().object()
                            .key("status").value("401")
                            .key("title").value("Unauthorized")
                            .key("detail").value("Invalid Credentials")
                            .endObject().endArray();
                    isError = true;
                }

                if (!isError) {
                    jsonObject.key("version-data").object().key("version").value(RepoVersion.getPhantomBotVersion()).key("commit").value(RepoVersion.getRepoVersion());
                    jsonObject.key("build-type").value(RepoVersion.getBuildType());
                    jsonObject.key("java-version").value(System.getProperty("java.runtime.version"));
                    jsonObject.key("os-version").value(System.getProperty("os.name"));
                    jsonObject.endObject();
                }

                jsonObject.endObject();
            } else {
                jsonObject.object().key("errors").array().object()
                        .key("status").value("406")
                        .key("title").value("Not Acceptable")
                        .key("detail").value("Query not acceptable")
                        .endObject().endArray().endObject();
                isError = true;
            }
        } else {
            jsonObject.object().key("errors").array().object()
                    .key("status").value("406")
                    .key("title").value("Not Acceptable")
                    .key("detail").value("Only Text frames are allowed")
                    .endObject().endArray().endObject();
            isError = true;
        }

        session.send(jsonObject.toString());
        if (isError) {
            session.close(WebSocketCloseStatus.POLICY_VIOLATION);
        } else {
            session.close(WebSocketCloseStatus.NORMAL_CLOSURE);
        }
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
        WsPanelRemoteLoginHandler other = (WsPanelRemoteLoginHandler) obj;
        return Objects.equals(authHandler, other.authHandler);
    }
}
