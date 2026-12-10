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
package tv.phantombot.config;

import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import tv.phantombot.web.WebSettings;
import tv.phantombot.web.panel.PanelLoginBootstrap;
import tv.phantombot.web.passkeys.PasskeyService;

import tv.phantombot.console.Logger;
import tv.phantombot.event.EventBus;
import tv.phantombot.event.jvm.PropertiesReloadedEvent;
import tv.phantombot.twitch.cache.ViewerCache;
import tv.phantombot.twitch.helix.Helix;

/**
 * Runs the bot's own steps after the properties were saved, in order, on the thread that saved them. Before the first,
 * {@link tv.phantombot.web.security.CredentialsService} rebuilds the sign-in values (order 50)
 *
 * @author mcawful
 */
@Component
final class PropertiesReloadListeners {

    private final CaselessProperties caselessProperties;
    private final PanelLoginBootstrap panelLoginBootstrap;
    private final Helix helix;
    private final EventBus eventBus;
    private final PasskeyService passkeyService;
    private final WebSettings webSettings;
    private final Logger logger;
    private final ViewerCache viewerCache;

    /**
     * Constructor
     *
     * @param caselessProperties the bot's properties
     * @param panelLoginBootstrap checks the panel login
     * @param helix the Twitch API client
     * @param eventBus the event bus of the scripts
     * @param passkeyService prints the setup link of the main login
     * @param webSettings tells whether the web server was started
     * @param logger the log, whose time zone is read again
     * @param viewerCache the viewer cache, which looks up the bot and broadcaster again
     */
    PropertiesReloadListeners(CaselessProperties caselessProperties, PanelLoginBootstrap panelLoginBootstrap,
            Helix helix, EventBus eventBus, PasskeyService passkeyService, WebSettings webSettings, Logger logger,
            ViewerCache viewerCache) {
        this.caselessProperties = caselessProperties;
        this.panelLoginBootstrap = panelLoginBootstrap;
        this.helix = helix;
        this.eventBus = eventBus;
        this.passkeyService = passkeyService;
        this.webSettings = webSettings;
        this.logger = logger;
        this.viewerCache = viewerCache;
    }

    /**
     * Checks the panel login, which can save the properties again
     *
     * @param event the event
     */
    @EventListener
    @Order(100)
    public void checkPanelLogin(BotPropertiesStoredEvent event) {
        tv.phantombot.console.debug.println("Check Panel Login");
        this.panelLoginBootstrap.checkPanelLogin();
    }

    /**
     * Prints a passkey setup link if the panel login signs in with passkeys only and has none
     *
     * @param event the event
     */
    @EventListener
    @Order(300)
    public void printSetupLink(BotPropertiesStoredEvent event) {
        if (this.webSettings.startup().webEnable()) {
            this.passkeyService.printStartupSetupLink(false);
        }
    }

    /**
     * Gives the Twitch API client the broadcaster token
     *
     * @param event the event
     */
    @EventListener
    @Order(400)
    public void setOAuth(BotPropertiesStoredEvent event) {
        tv.phantombot.console.debug.println("Set OAuth");
        this.helix.setOAuth(this.caselessProperties.getProperty("apioauth", ""));
    }

    /**
     * Reads the time zone of the log again
     *
     * @param event the event
     */
    @EventListener
    @Order(500)
    public void updateLogTimeZone(BotPropertiesStoredEvent event) {
        this.logger.updateTimeZone();
    }

    /**
     * Looks up the bot and broadcaster again, if the viewer cache is running
     *
     * @param event the event
     */
    @EventListener
    @Order(600)
    public void updateBroadcasterBot(BotPropertiesStoredEvent event) {
        this.viewerCache.updateBroadcasterBotLater();
    }

    /**
     * Tells the scripts (the {@code propertiesReloaded} hook) that the properties were reloaded
     *
     * @param event the event
     */
    @EventListener
    @Order(1000)
    public void postPropertiesReloaded(BotPropertiesStoredEvent event) {
        tv.phantombot.console.debug.println("Post PropertiesReloaded");
        this.eventBus.postAsync(new PropertiesReloadedEvent());
    }
}
