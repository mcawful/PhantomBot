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

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import tv.phantombot.web.WebSettings;
import tv.phantombot.web.panel.PanelLoginBootstrap;
import tv.phantombot.web.passkeys.PasskeyService;

import tv.phantombot.event.EventBus;
import tv.phantombot.event.jvm.PropertiesReloadedEvent;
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
    private final ObjectProvider<PanelLoginBootstrap> panelLoginBootstrapProvider;
    private final ObjectProvider<Helix> helixProvider;
    private final EventBus eventBus;
    private final PasskeyService passkeyService;
    private final WebSettings webSettings;

    /**
     * Constructor
     *
     * @param caselessProperties the bot's properties
     * @param panelLoginBootstrapProvider checks the panel login
     * @param helixProvider the Twitch API client
     * @param eventBus the event bus of the scripts
     * @param passkeyService prints the setup link of the main login
     * @param webSettings tells whether the web server was started
     */
    PropertiesReloadListeners(CaselessProperties caselessProperties, ObjectProvider<PanelLoginBootstrap> panelLoginBootstrapProvider,
            ObjectProvider<Helix> helixProvider, EventBus eventBus, PasskeyService passkeyService, WebSettings webSettings) {
        this.caselessProperties = caselessProperties;
        this.panelLoginBootstrapProvider = panelLoginBootstrapProvider;
        this.helixProvider = helixProvider;
        this.eventBus = eventBus;
        this.passkeyService = passkeyService;
        this.webSettings = webSettings;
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
        this.panelLoginBootstrapProvider.getObject().checkPanelLogin();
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
        this.helixProvider.getObject().setOAuth(this.caselessProperties.getProperty("apioauth", ""));
    }

    /**
     * Tells the event bus listeners and the scripts that the properties were reloaded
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
