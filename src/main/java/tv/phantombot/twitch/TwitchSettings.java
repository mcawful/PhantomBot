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

import org.springframework.stereotype.Component;

import tv.phantombot.config.CaselessProperties;

/**
 * The Twitch channel and chat settings from {@code botlogin.txt}
 * <p>
 * Each value is read again at each call. The tokens and the Twitch application's credentials are not here: the sign-in flows and
 * {@link tv.phantombot.web.security.CredentialsService} own them
 *
 * @author mcawful
 */
@Component
public final class TwitchSettings {

    private final CaselessProperties caselessProperties;

    /**
     * Constructor
     *
     * @param caselessProperties the bot's settings
     */
    public TwitchSettings(CaselessProperties caselessProperties) {
        this.caselessProperties = caselessProperties;
    }

    /**
     * Returns the Twitch channel the bot works in, as written in the settings
     *
     * @return the channel; empty if not set
     */
    public String channel() {
        /**
         * @botproperty channel - The Twitch channel the bot will operate in
         * @botpropertycatsort channel 30 10 Admin
         * @botpropertyrestart channel
         */
        return this.caselessProperties.getProperty("channel", "");
    }

    /**
     * Returns the bot owner, as written in the settings
     *
     * @return the owner; the channel if not set
     */
    public String owner() {
        /**
         * @botproperty owner - The name of the bot owner, who has administrator privileges to the bot. Default: the `channel`
         * @botpropertycatsort owner 40 10 Admin
         * @botpropertyrestart owner
         */
        return this.caselessProperties.getProperty("owner", this.channel());
    }

    /**
     * Returns the command prefix for Twitch
     *
     * @return the prefix
     */
    public char commandPrefix() {
        /**
         * @botproperty commandprefix - A single character, used as the command prefix for Twitch. Default `'!'`
         * @botpropertycatsort commandprefix 100 20 Twitch
         */
        return this.caselessProperties.getPropertyAsChar("commandprefix", '!');
    }

    /**
     * Returns whether chat messages are sent through the Twitch API with the app token when possible
     *
     * @return {@code true} unless {@code sendmessagesasapp} is off
     */
    public boolean sendMessagesAsApp() {
        /**
         * @botproperty sendmessagesasapp - If `true`, send chat messages using Twitch API and an app token if possible, instead of IRC. Default `true`
         * @botpropertycatsort sendmessagesasapp  850 20 Twitch
         */
        return this.caselessProperties.getPropertyAsBoolean("sendmessagesasapp", true);
    }

    /**
     * Returns whether chat messages sent through the Twitch API stay out of shared chats
     *
     * @return {@code true} unless {@code sendmessagestocasterchatonly} is off
     */
    public boolean sendMessagesToCasterChatOnly() {
        /**
         * @botproperty sendmessagestocasterchatonly - If `true`, chat messages sent using Twitch API and an app token are only sent to the broadcasters chat, not to shared chats. Default `true`
         * @botpropertycatsort sendmessagestocasterchatonly  840 20 Twitch
         */
        return this.caselessProperties.getPropertyAsBoolean("sendmessagestocasterchatonly", true);
    }

    /**
     * Returns whether the redirected chat commands are sent as the broadcaster
     *
     * @return {@code true} if {@code usebroadcasterforchatcommands} is on
     */
    public boolean useBroadcasterForChatCommands() {
        /**
         * @botproperty usebroadcasterforchatcommands - If `true`, certain redirected chat commands are sent as the broadcaster. Default `false`
         * @botpropertycatsort usebroadcasterforchatcommands 800 20 Twitch
         */
        return this.caselessProperties.getPropertyAsBoolean("usebroadcasterforchatcommands", false);
    }

    /**
     * Returns whether Twitch chat is printed to the console
     *
     * @return {@code true} unless {@code printtwitchchattoconsole} is off
     */
    public boolean printTwitchChatToConsole() {
        /**
         * @botproperty printtwitchchattoconsole - If `true`, Twitch chat is printed to the console. Default `true`
         * @botpropertycatsort printtwitchchattoconsole 900 20 Twitch
         */
        return this.caselessProperties.getPropertyAsBoolean("printtwitchchattoconsole", true);
    }

    /**
     * Returns the time before the channel counts as offline
     *
     * @return the delay, in seconds
     */
    public int offlineDelay() {
        /**
         * @botproperty offlinedelay - The delay, in seconds, before the `channel` is confirmed to be offline. Default `30`
         * @botpropertycatsort offlinedelay 200 20 Twitch
         */
        return this.caselessProperties.getPropertyAsInt("offlinedelay", 30);
    }

    /**
     * Returns the time after the channel went offline before it can count as online again
     *
     * @return the timeout, in seconds
     */
    public int offlineTimeout() {
        /**
         * @botproperty offlinetimeout - The timeout, in seconds, after `channel` goes offline before it can be online. Default `300`
         * @botpropertycatsort offlinetimeout 210 20 Twitch
         */
        return this.caselessProperties.getPropertyAsInt("offlinetimeout", 300);
    }

    /**
     * Returns whether all followers are loaded into the cache
     *
     * @return {@code true} if {@code pullallfollowers} is on
     */
    public boolean pullAllFollowers() {
        /**
         * @botproperty pullallfollowers - If `true`, pull all followers into the cache on startup; otherwise, only the first 50k. Default `false`
         * @botpropertycatsort pullallfollowers 300 20 Twitch
         */
        return this.caselessProperties.getPropertyAsBoolean("pullallfollowers", false);
    }
}
