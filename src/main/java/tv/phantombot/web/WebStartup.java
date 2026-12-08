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

import tv.phantombot.app.StopCoordinator;
import tv.phantombot.app.StopCoordinator.Step;
import tv.phantombot.config.CaselessProperties;
import tv.phantombot.web.panel.PanelLoginBootstrap;
import tv.phantombot.web.passkeys.PasskeyService;
import tv.phantombot.web.server.HTTPWSServer;

/**
 * Starts the web server and its endpoints, and closes the server when the bot stops
 *
 * @author mcawful
 */
@Component
public final class WebStartup {

    private final CaselessProperties caselessProperties;
    private final ObjectProvider<HTTPWSServer> httpWsServerProvider;
    private final PanelLoginBootstrap panelLoginBootstrap;
    private final ObjectProvider<WebEndpoints> webEndpointsProvider;
    private final PasskeyService passkeyService;
    /**
     * Set once the web server has been created, so that the bot does not create it at shutdown only to close it
     */
    private volatile boolean started = false;

    /**
     * Constructor; registers the step that closes the web server
     *
     * @param caselessProperties the {@link CaselessProperties}
     * @param httpWsServerProvider provides the {@link HTTPWSServer}
     * @param panelLoginBootstrap the {@link PanelLoginBootstrap}
     * @param stopCoordinator the {@link StopCoordinator}
     * @param webEndpointsProvider provides the {@link WebEndpoints}
     * @param passkeyService prints the setup link of the main login
     */
    WebStartup(CaselessProperties caselessProperties, ObjectProvider<HTTPWSServer> httpWsServerProvider, PanelLoginBootstrap panelLoginBootstrap,
            StopCoordinator stopCoordinator, ObjectProvider<WebEndpoints> webEndpointsProvider, PasskeyService passkeyService) {
        this.caselessProperties = caselessProperties;
        this.httpWsServerProvider = httpWsServerProvider;
        this.panelLoginBootstrap = panelLoginBootstrap;
        this.webEndpointsProvider = webEndpointsProvider;
        this.passkeyService = passkeyService;

        stopCoordinator.register(Step.WEB_SERVER, () -> {
            /* Check to see if the web server was started */
            if (this.started) {
                tv.phantombot.console.out.println("Shutting down all web socket/http servers...");
                tv.phantombot.console.debug.println("Shutdown HTTP server");
                this.httpWsServerProvider.getObject().close();
            }
        });
    }

    /**
     * Starts the web server and registers the handlers, if {@code webenable} is on
     *
     * @return {@code false} if the port is in use and the bot has to exit
     */
    public boolean start() {
        /* Is the web toggle enabled? */
        /**
         * @botproperty webenable - If `true`, the bots webserver is started. Default `true`
         * @botpropertycatsort webenable 300 700 HTTP/WS
         * @botpropertyrestart webenable
         */
        if (this.caselessProperties.getPropertyAsBoolean("webenable", true)) {
            tv.phantombot.console.debug.println("Check Panel Login");
            this.panelLoginBootstrap.checkPanelLogin();
            this.passkeyService.printStartupSetupLink(false);
            tv.phantombot.console.debug.println("Init Web Server");
            if (!HTTPWSServer.checkPortAvailable(this.caselessProperties)) {
                return false;
            }
            this.httpWsServerProvider.getObject();
            this.started = true;
            this.webEndpointsProvider.getObject().startCore();
        }

        return true;
    }

    /**
     * Starts the endpoints that need the Twitch connection
     */
    public void startTwitchEndpoints() {
        /* Is the music toggled on? */
        /**
         * @botproperty musicenable - If `true`, enables the websocket handler for the Song Request/YouTube player. Default `true`
         * @botpropertycatsort musicenable 500 50 Misc
         * @botpropertyrestart musicenable
         */
        this.webEndpointsProvider.getObject().startTwitchEndpoints(this.caselessProperties.getPropertyAsBoolean("musicenable", true));
    }
}
