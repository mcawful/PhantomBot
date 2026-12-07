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
package tv.phantombot.twitch;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import tv.phantombot.config.CaselessProperties;
import tv.phantombot.twitch.auth.TwitchValidate;

/**
 * Tells the bot's Twitch login, the channel it works in, and whether a Discord token is set
 *
 * @author mcawful
 */
@Component
public final class BotIdentity {

    private final CaselessProperties caselessProperties;
    private final ObjectProvider<TwitchValidate> twitchValidateProvider;

    /**
     * Constructor
     *
     * @param caselessProperties the {@link CaselessProperties}
     * @param twitchValidateProvider provides the {@link TwitchValidate}
     */
    BotIdentity(CaselessProperties caselessProperties, ObjectProvider<TwitchValidate> twitchValidateProvider) {
        this.caselessProperties = caselessProperties;
        this.twitchValidateProvider = twitchValidateProvider;
    }

    /**
     * Returns the bot's Twitch login, from the validation of the chat token
     *
     * @return the bot name
     */
    public String getBotName() {
        return this.twitchValidateProvider.getObject().getChatLogin();
    }

    /**
     * Returns the Twitch channel the bot works in, in lower case
     *
     * @return the channel name; empty if it is not set
     */
    public String getChannelName() {
        /**
         * @botproperty channel - The Twitch channel the bot will operate in
         * @botpropertycatsort channel 30 10 Admin
         * @botpropertyrestart channel
         */
        return this.caselessProperties.getProperty("channel", "").toLowerCase();
    }

    /**
     * Indicates if a Discord token is set
     *
     * @return {@code true} if {@code discord_token} is not empty
     */
    public boolean hasDiscordToken() {
        return !this.caselessProperties.getProperty("discord_token", "").isEmpty();
    }
}
