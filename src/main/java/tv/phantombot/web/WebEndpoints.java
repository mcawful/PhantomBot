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
package tv.phantombot.web;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import tv.phantombot.web.api.ApiController;
import tv.phantombot.web.oauth.OAuthController;
import tv.phantombot.web.overlay.WsAlertsPollsHandler;
import tv.phantombot.web.pages.OpenPagesController;
import tv.phantombot.web.pages.PanelPagesController;
import tv.phantombot.web.panel.WsPanelHandler;
import tv.phantombot.web.panel.WsPanelRemoteLoginHandler;
import tv.phantombot.web.server.WebHandlerRegistry;
import tv.phantombot.web.setup.SetupController;
import tv.phantombot.web.ytplayer.WsYTHandler;

/**
 * Registers the bot's web handlers, which Spring creates the first time they are registered
 * <p>
 * The core pages and the panel sockets are registered when the web server has started. The alerts and Song Requests sockets are registered once
 * the bot has signed in to Twitch, since the script files their pages read are only written then
 *
 * @author mcawful
 */
@Component
public final class WebEndpoints {

    /**
     * The registered handlers, which the controllers' paths are added to
     */
    private final WebHandlerRegistry registry;
    private final ObjectProvider<OpenPagesController> openPages;
    private final ObjectProvider<SetupController> setup;
    private final ObjectProvider<ApiController> apiController;
    private final ObjectProvider<PanelPagesController> panelPages;
    private final ObjectProvider<OAuthController> oauthController;
    private final ObjectProvider<WsPanelHandler> panelSocket;
    private final ObjectProvider<WsPanelRemoteLoginHandler> remoteLoginHandler;
    private final ObjectProvider<WsAlertsPollsHandler> alertsSocket;
    private final ObjectProvider<WsYTHandler> ytPlayer;
    /**
     * The panel socket, once registered
     */
    private volatile WsPanelHandler registeredPanelSocket = null;
    /**
     * The alerts socket, once registered
     */
    private volatile WsAlertsPollsHandler registeredAlertsSocket = null;
    /**
     * The Song Requests player socket, once registered
     */
    private volatile WsYTHandler registeredYtPlayer = null;

    /**
     * Constructor
     *
     * @param registry the registered handlers, which the controllers' paths are added to
     * @param openPages provides the controller of the pages that need no login
     * @param setup provides the controller of the Bot Setup page
     * @param apiController provides the controller of the API paths
     * @param panelPages provides the controller of the panel and the Song Requests player
     * @param oauthController provides the controller of the OAuth pages
     * @param panelSocket provides the panel socket
     * @param remoteLoginHandler provides the socket of the remote panel login
     * @param alertsSocket provides the alerts socket
     * @param ytPlayer provides the Song Requests player socket
     */
    WebEndpoints(WebHandlerRegistry registry, ObjectProvider<OpenPagesController> openPages, ObjectProvider<SetupController> setup,
            ObjectProvider<ApiController> apiController, ObjectProvider<PanelPagesController> panelPages,
            ObjectProvider<OAuthController> oauthController, ObjectProvider<WsPanelHandler> panelSocket,
            ObjectProvider<WsPanelRemoteLoginHandler> remoteLoginHandler, ObjectProvider<WsAlertsPollsHandler> alertsSocket,
            ObjectProvider<WsYTHandler> ytPlayer) {
        this.registry = registry;
        this.openPages = openPages;
        this.setup = setup;
        this.apiController = apiController;
        this.panelPages = panelPages;
        this.oauthController = oauthController;
        this.panelSocket = panelSocket;
        this.remoteLoginHandler = remoteLoginHandler;
        this.alertsSocket = alertsSocket;
        this.ytPlayer = ytPlayer;
    }

    /**
     * Registers the core pages and the panel sockets, after the web server has started
     */
    public void startCore() {
        tv.phantombot.console.debug.println("Register NoAuth handler");
        this.registry.registerRoutes(this.openPages.getObject());
        tv.phantombot.console.debug.println("Register Setup handler");
        this.registry.registerRoutes(this.setup.getObject());
        tv.phantombot.console.debug.println("Register Authenticated handler");
        this.registry.registerRoutes(this.apiController.getObject());
        tv.phantombot.console.debug.println("Register Panel handler");
        this.registry.registerRoutes(this.panelPages.getObject());
        tv.phantombot.console.debug.println("Register OAuth handler");
        this.registry.registerRoutes(this.oauthController.getObject());
        tv.phantombot.console.debug.println("Register WS Panel handler");
        this.registeredPanelSocket = (WsPanelHandler) this.panelSocket.getObject().register();
        tv.phantombot.console.debug.println("Register WS Remote handler");
        this.remoteLoginHandler.getObject().register();
    }

    /**
     * Registers the alerts socket, and the Song Requests player socket if asked to. Call it after
     * {@link tv.phantombot.web.security.CredentialsService#publish()}
     * <p>
     * They are registered even when the web server is off, as before, so the scripts can still use them
     *
     * @param music {@code true} to register the Song Requests player socket
     */
    public void startTwitchEndpoints(boolean music) {
        tv.phantombot.console.debug.println("Register Alerts handler");
        this.registeredAlertsSocket = (WsAlertsPollsHandler) this.alertsSocket.getObject().register();

        if (music) {
            tv.phantombot.console.debug.println("Register YT handler");
            this.registeredYtPlayer = (WsYTHandler) this.ytPlayer.getObject().register();
        }
    }

    /**
     * Returns the panel socket
     *
     * @return the socket; {@code null} if the web server is off or not started yet
     */
    public WsPanelHandler panelSocketOrNull() {
        return this.registeredPanelSocket;
    }

    /**
     * Returns the alerts socket
     *
     * @return the socket; {@code null} until the bot has signed in to Twitch
     */
    public WsAlertsPollsHandler alertsSocketOrNull() {
        return this.registeredAlertsSocket;
    }

    /**
     * Returns the Song Requests player socket
     *
     * @return the socket; {@code null} if {@code musicenable} is off or until the bot has signed in to Twitch
     */
    public WsYTHandler ytPlayerOrNull() {
        return this.registeredYtPlayer;
    }
}
