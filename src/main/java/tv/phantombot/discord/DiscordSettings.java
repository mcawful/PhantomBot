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
package tv.phantombot.discord;

import org.springframework.stereotype.Component;

import tv.phantombot.config.CaselessProperties;

/**
 * The Discord settings from {@code botlogin.txt}
 * <p>
 * Each value is read again at each call
 *
 * @author mcawful
 */
@Component
public final class DiscordSettings {

    private static final int CONNECTTIMEOUT = 30;
    private static final int GUILDIDTIMEOUT = 5;

    private final CaselessProperties caselessProperties;

    /**
     * Constructor
     *
     * @param caselessProperties the bot's settings
     */
    public DiscordSettings(CaselessProperties caselessProperties) {
        this.caselessProperties = caselessProperties;
    }

    /**
     * Returns the Discord bot token
     *
     * @return the token; empty if not set
     */
    public String discordToken() {
        /**
         * @botproperty discord_token - The Bot token from the Discord Developer portal
         * @botpropertycatsort discord_token 10 200 Discord
         * @botpropertyrestart discord_token
         */
        return this.caselessProperties.getProperty("discord_token", "");
    }

    /**
     * Returns whether the bot's last Discord activity is set again when it connects
     *
     * @return {@code true} unless {@code discord_restore_presence} is off
     */
    public boolean discordRestorePresence() {
        /**
         * @botproperty discord_restore_presence - If `true`, the bots current Discord activity (_Playing foo_) is restored on startup. Default `true`
         * @botpropertycatsort discord_restore_presence 50 200 Discord
         */
        return this.caselessProperties.getPropertyAsBoolean("discord_restore_presence", true);
    }

    /**
     * Returns the time connecting to Discord may take
     *
     * @return the timeout, in seconds
     */
    public int discordConnectTimeout() {
        /**
         * @botproperty discord_connect_timeout - The timeout for connecting to Discord, in seconds. Default `30`
         * @botpropertycatsort discord_connect_timeout 50 300 Discord
         */
        return this.caselessProperties.getPropertyAsInt("discord_connect_timeout", CONNECTTIMEOUT);
    }

    /**
     * Returns the time getting the guild may take
     *
     * @return the timeout, in seconds
     */
    public int discordGuildTimeout() {
        /**
         * @botproperty discord_guild_timeout - The timeout for getting the guild, in seconds. Default `5`
         * @botpropertycatsort discord_guild_timeout 50 300 Discord
         */
        return this.caselessProperties.getPropertyAsInt("discord_guild_timeout", GUILDIDTIMEOUT);
    }

    /**
     * Returns the time getting the guild ID may take
     *
     * @return the timeout, in seconds
     */
    public int discordGuildIdTimeout() {
        /**
         * @botproperty discord_guildid_timeout - The timeout for getting the guild ID, in seconds. Default `5`
         * @botpropertycatsort discord_guildid_timeout 50 300 Discord
         */
        return this.caselessProperties.getPropertyAsInt("discord_guildid_timeout", GUILDIDTIMEOUT);
    }

    /**
     * Returns the guild the bot uses
     *
     * @return the guild ID; {@code 0} to print the guilds found; {@code -1} if not set, to use the first guild found
     */
    public long discordGuildId() {
        /**
         * @botproperty discord_guildid - If `0`, the bot will print detected Discord Guild IDs to console on startup. If set to a valid Guild ID, the bot will use that guild for all Discord functions. If unset, the first found guild is used. Default `unset`
         * @botpropertycatsort discord_guildid 60 200 Discord
         */
        return this.caselessProperties.containsKey("discord_guildid") ? this.caselessProperties.getPropertyAsLong("discord_guildid", 0L) : -1L;
    }

    /**
     * Returns whether Discord chat is printed to the console
     *
     * @return {@code true} unless {@code printdiscordchattoconsole} is off
     */
    public boolean printDiscordChatToConsole() {
        /**
         * @botproperty printdiscordchattoconsole - If `true`, Discord chat is printed to the console. Default `true`
         * @botpropertycatsort printdiscordchattoconsole 900 150 Discord
         */
        return this.caselessProperties.getPropertyAsBoolean("printdiscordchattoconsole", true);
    }

    /**
     * Returns the command prefix for Discord
     *
     * @return the prefix
     */
    public char discordCommandPrefix() {
        /**
         * @botproperty discordcommandprefix - A single character, used as the command prefix for Discord. Default `'!'`
         * @botpropertycatsort discordcommandprefix 50 150 Discord
         */
        return this.caselessProperties.getPropertyAsChar("discordcommandprefix", '!');
    }
}
