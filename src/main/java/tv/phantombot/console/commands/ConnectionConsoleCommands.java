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
package tv.phantombot.console.commands;

import java.util.List;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import tv.phantombot.app.BotInfo;
import tv.phantombot.discord.DiscordAPI;
import tv.phantombot.twitch.auth.TwitchAuthService;
import tv.phantombot.twitch.tmi.ChatConnectionService;

/**
 * Console commands for the Twitch and Discord connections and the bot information
 *
 * @author mcawful
 */
@Component
final class ConnectionConsoleCommands implements ConsoleCommand {

    /**
     * The commands this bean runs
     */
    static final List<String> NAMES = List.of("forceoauthrefresh", "botinfo", "discordreconnect", "reconnect");

    private final ChatConnectionService chatConnectionService;
    private final ObjectProvider<DiscordAPI> discordApiProvider;
    private final ObjectProvider<TwitchAuthService> twitchAuthServiceProvider;

    /**
     * Constructor
     *
     * @param chatConnectionService the {@link ChatConnectionService}
     * @param discordApiProvider provides the {@link DiscordAPI}
     * @param twitchAuthServiceProvider provides the {@link TwitchAuthService}
     */
    ConnectionConsoleCommands(ChatConnectionService chatConnectionService, ObjectProvider<DiscordAPI> discordApiProvider, ObjectProvider<TwitchAuthService> twitchAuthServiceProvider) {
        this.chatConnectionService = chatConnectionService;
        this.discordApiProvider = discordApiProvider;
        this.twitchAuthServiceProvider = twitchAuthServiceProvider;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<String> names() {
        return NAMES;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void run(String message, String arguments, String[] argument) {
        /**
         * @consolecommand forceoauthrefresh - Refreshes both Twitch OAuth tokens,
         *                 except a token that was refreshed in the last 15 minutes.
         */
        if (message.equalsIgnoreCase("forceoauthrefresh")) {
            this.twitchAuthServiceProvider.getObject().getAuthFlow().refresh();
            return;
        }

        /**
         * @consolecommand botinfo - Prints the bot information in the console.
         */
        if (message.equalsIgnoreCase("botinfo")) {
            tv.phantombot.console.out.println(BotInfo.systemInfo());
            return;
        }

        /**
         * @consolecommand discordreconnect - Reconnects to Discord.
         */
        if (message.equalsIgnoreCase("discordreconnect")) {
            tv.phantombot.console.out.println("[CONSOLE] Executing discordreconnect");

            this.discordApiProvider.getObject().reconnect();
            return;
        }

        /**
         * @consolecommand reconnect - Reconnects to TMI and EventSub.
         */
        if (message.equalsIgnoreCase("reconnect")) {
            tv.phantombot.console.out.println("[CONSOLE] Executing TMI and EventSub reconnect");

            this.chatConnectionService.reconnect();
            return;
        }
    }
}
