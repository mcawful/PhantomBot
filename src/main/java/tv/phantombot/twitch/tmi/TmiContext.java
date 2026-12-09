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
package tv.phantombot.twitch.tmi;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import tv.phantombot.app.DebugSettings;
import tv.phantombot.config.CaselessProperties;
import tv.phantombot.event.EventBus;
import tv.phantombot.twitch.BotIdentity;
import tv.phantombot.twitch.TwitchSettings;
import tv.phantombot.twitch.auth.TwitchValidate;
import tv.phantombot.twitch.cache.ViewerCache;
import tv.phantombot.twitch.helix.Helix;
import tv.phantombot.util.Reflect;

/**
 * What the chat classes need from the rest of the bot: the {@link TwitchSession}, the {@link TwitchMessageInterface}, every processor
 * and the ping check get it when they are made
 * <p>
 * The beans that start work are reached through providers, so they are made only when a chat class first uses them
 *
 * @author mcawful
 */
@Component
public final class TmiContext {

    private final BotIdentity botIdentity;
    private final ObjectProvider<ChatConnectionService> chatConnectionServiceProvider;
    private final DebugSettings debugSettings;
    private final EventBus eventBus;
    private final ObjectProvider<Helix> helixProvider;
    private final CaselessProperties properties;
    private final Reflect reflect;
    private final TMISlashCommands slashCommands;
    private final TwitchSettings twitchSettings;
    private final ObjectProvider<TwitchValidate> twitchValidateProvider;
    private final ObjectProvider<ViewerCache> viewerCacheProvider;

    /**
     * Constructor
     *
     * @param botIdentity gives the bot and channel names
     * @param chatConnectionServiceProvider provides the {@link ChatConnectionService}, which holds the session and the connection
     * @param debugSettings the debug settings
     * @param eventBus gets the chat events
     * @param helixProvider provides the {@link Helix}
     * @param caselessProperties the bot's settings
     * @param reflect finds the processors
     * @param slashCommands runs the slash commands through Helix
     * @param twitchSettings the Twitch settings
     * @param twitchValidateProvider provides the {@link TwitchValidate}
     * @param viewerCacheProvider provides the {@link ViewerCache}
     */
    TmiContext(BotIdentity botIdentity, ObjectProvider<ChatConnectionService> chatConnectionServiceProvider, DebugSettings debugSettings,
            EventBus eventBus, ObjectProvider<Helix> helixProvider, CaselessProperties caselessProperties, Reflect reflect,
            TMISlashCommands slashCommands, TwitchSettings twitchSettings, ObjectProvider<TwitchValidate> twitchValidateProvider,
            ObjectProvider<ViewerCache> viewerCacheProvider) {
        this.botIdentity = botIdentity;
        this.chatConnectionServiceProvider = chatConnectionServiceProvider;
        this.debugSettings = debugSettings;
        this.eventBus = eventBus;
        this.helixProvider = helixProvider;
        this.properties = caselessProperties;
        this.reflect = reflect;
        this.slashCommands = slashCommands;
        this.twitchSettings = twitchSettings;
        this.twitchValidateProvider = twitchValidateProvider;
        this.viewerCacheProvider = viewerCacheProvider;
    }

    /**
     * Returns the bot's name
     *
     * @return the bot's name
     */
    public String botName() {
        return this.botIdentity.getBotName();
    }

    /**
     * Returns the channel's name
     *
     * @return the channel's name
     */
    public String channelName() {
        return this.botIdentity.getChannelName();
    }

    /**
     * Returns the chat session
     *
     * @return the session; {@code null} until the chat connection has been started
     */
    public TwitchSession session() {
        return this.chatConnectionServiceProvider.getObject().getSession();
    }

    /**
     * Returns the connection to Twitch chat
     *
     * @return the connection; {@code null} until the chat connection has been started
     */
    public TwitchMessageInterface tmi() {
        return this.chatConnectionServiceProvider.getObject().getTMI();
    }

    /**
     * Returns the debug settings
     *
     * @return the debug settings
     */
    public DebugSettings debugSettings() {
        return this.debugSettings;
    }

    /**
     * Returns the event bus
     *
     * @return the event bus
     */
    public EventBus eventBus() {
        return this.eventBus;
    }

    /**
     * Returns the Twitch API
     *
     * @return the {@link Helix}
     */
    public Helix helix() {
        return this.helixProvider.getObject();
    }

    /**
     * Returns the bot's settings
     *
     * @return the settings
     */
    public CaselessProperties properties() {
        return this.properties;
    }

    /**
     * Returns the class scanner, which finds the processors
     *
     * @return the {@link Reflect}
     */
    public Reflect reflect() {
        return this.reflect;
    }

    /**
     * Returns the slash commands, which are run through Helix
     *
     * @return the {@link TMISlashCommands}
     */
    public TMISlashCommands slashCommands() {
        return this.slashCommands;
    }

    /**
     * Returns the Twitch settings
     *
     * @return the Twitch settings
     */
    public TwitchSettings twitchSettings() {
        return this.twitchSettings;
    }

    /**
     * Returns the token check
     *
     * @return the {@link TwitchValidate}
     */
    public TwitchValidate twitchValidate() {
        return this.twitchValidateProvider.getObject();
    }

    /**
     * Returns the viewer cache
     *
     * @return the {@link ViewerCache}
     */
    public ViewerCache viewerCache() {
        return this.viewerCacheProvider.getObject();
    }
}
