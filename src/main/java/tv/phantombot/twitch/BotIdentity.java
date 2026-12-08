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

import tv.phantombot.discord.DiscordSettings;
import tv.phantombot.twitch.auth.TwitchValidate;

/**
 * Tells the bot's Twitch login, the channel it works in, and whether a Discord token is set
 *
 * @author mcawful
 */
@Component
public final class BotIdentity {

    private final DiscordSettings discordSettings;
    private final TwitchSettings twitchSettings;
    private final ObjectProvider<TwitchValidate> twitchValidateProvider;

    /**
     * Constructor
     *
     * @param discordSettings the {@link DiscordSettings}
     * @param twitchSettings the {@link TwitchSettings}
     * @param twitchValidateProvider provides the {@link TwitchValidate}
     */
    BotIdentity(DiscordSettings discordSettings, TwitchSettings twitchSettings, ObjectProvider<TwitchValidate> twitchValidateProvider) {
        this.discordSettings = discordSettings;
        this.twitchSettings = twitchSettings;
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
        return this.twitchSettings.channel().toLowerCase();
    }

    /**
     * Indicates if a Discord token is set
     *
     * @return {@code true} if {@code discord_token} is not empty
     */
    public boolean hasDiscordToken() {
        return !this.discordSettings.discordToken().isEmpty();
    }
}
