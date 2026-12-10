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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import tv.phantombot.console.Logger;
import tv.phantombot.event.EventBus;
import tv.phantombot.event.jvm.PropertiesReloadedEvent;
import tv.phantombot.twitch.cache.ViewerCache;
import tv.phantombot.twitch.helix.Helix;
import tv.phantombot.web.WebSettings;
import tv.phantombot.web.panel.PanelLoginBootstrap;
import tv.phantombot.web.panel.user.ConfigLogins;
import tv.phantombot.web.passkeys.PasskeyService;
import tv.phantombot.web.security.CredentialsService;
import tv.phantombot.web.server.WebServerSettings;

/**
 * Checks the order of the steps that run when the bot's settings are saved: the credentials first, then the panel login, the setup link,
 * the Twitch API token, the log time zone, the bot and broadcaster lookup, and last the event that tells the scripts; and that a step that
 * fails stops the steps after it
 *
 * @author mcawful
 */
class PropertiesReloadOrderTest {

    private final ConfigLogins configLogins = mock(ConfigLogins.class);
    private final PanelLoginBootstrap panelLoginBootstrap = mock(PanelLoginBootstrap.class);
    private final PasskeyService passkeyService = mock(PasskeyService.class);
    private final Helix helix = mock(Helix.class);
    private final EventBus eventBus = mock(EventBus.class);
    private final WebSettings webSettings = mock(WebSettings.class);
    private final Logger logger = mock(Logger.class);
    private final ViewerCache viewerCache = mock(ViewerCache.class);

    @BeforeEach
    void setSettings() {
        CaselessProperties.instance().setProperty("webauth", "madeUpRw1");
        CaselessProperties.instance().setProperty("apioauth", "oauth:madeupapi1");
        when(this.webSettings.startup()).thenReturn(new WebServerSettings("", 25000, false, "", "", "", true, false));
    }

    @AfterEach
    void removeSettings() {
        CaselessProperties.instance().remove("webauth");
        CaselessProperties.instance().remove("apioauth");
    }

    /**
     * An application context with the real credentials service and reload steps, and mocks for what the steps call
     *
     * @return the context, refreshed
     */
    private AnnotationConfigApplicationContext context() {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.registerBean("caselessProperties", CaselessProperties.class, CaselessProperties::instance);
        context.registerBean(ConfigLogins.class, () -> this.configLogins);
        context.registerBean(PanelLoginBootstrap.class, () -> this.panelLoginBootstrap);
        context.registerBean(PasskeyService.class, () -> this.passkeyService);
        // As a ready object, so Spring does not run the client's start method on the mock
        context.getBeanFactory().registerSingleton("helix", this.helix);
        context.registerBean(EventBus.class, () -> this.eventBus);
        context.registerBean(WebSettings.class, () -> this.webSettings);
        context.getBeanFactory().registerSingleton("logger", this.logger);
        context.getBeanFactory().registerSingleton("viewerCache", this.viewerCache);
        context.register(CredentialsService.class, PropertiesReloadListeners.class);
        context.refresh();
        return context;
    }

    /**
     * The steps run in order 50, 100, 300, 400, 500, 600 and 1000, and the credentials service holds the new settings afterwards
     */
    @Test
    void runsTheStepsInOrder() {
        try (AnnotationConfigApplicationContext context = this.context()) {
            CaselessProperties.instance().setProperty("webauth", "madeUpRw2");
            context.publishEvent(new BotPropertiesStoredEvent());

            InOrder order = inOrder(this.configLogins, this.panelLoginBootstrap, this.passkeyService, this.helix, this.logger,
                    this.viewerCache, this.eventBus);
            order.verify(this.configLogins).rebuild();
            order.verify(this.panelLoginBootstrap).checkPanelLogin();
            order.verify(this.passkeyService).printStartupSetupLink(false);
            order.verify(this.helix).setOAuth("oauth:madeupapi1");
            order.verify(this.logger).updateTimeZone();
            order.verify(this.viewerCache).updateBroadcasterBotLater();
            order.verify(this.eventBus).postAsync(any(PropertiesReloadedEvent.class));
            assertEquals("madeUpRw2", context.getBean(CredentialsService.class).current().webAuth());
        }
    }

    /**
     * A step that throws stops the steps after it, and the save sees the exception
     */
    @Test
    void stopsAtAFailingStep() {
        doThrow(new IllegalStateException("Made-up failure")).when(this.panelLoginBootstrap).checkPanelLogin();

        try (AnnotationConfigApplicationContext context = this.context()) {
            assertThrows(IllegalStateException.class, () -> context.publishEvent(new BotPropertiesStoredEvent()));

            verify(this.configLogins).rebuild();
            verifyNoInteractions(this.passkeyService, this.helix, this.logger, this.viewerCache, this.eventBus);
        }
    }
}
