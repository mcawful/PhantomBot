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
package tv.phantombot.web.panel.actions;

import org.springframework.stereotype.Component;

import tv.phantombot.app.BotState;
import tv.phantombot.event.EventBus;
import tv.phantombot.event.console.ConsoleInputEvent;
import tv.phantombot.script.CommandDispatcher;
import tv.phantombot.twitch.BotIdentity;
import tv.phantombot.web.panel.PanelAccess;
import tv.phantombot.web.panel.PanelBroadcaster;

/**
 * Runs the chat commands and console commands sent from the panel
 *
 * @author mcawful
 */
@Component
public class ChatCommandActions {

    private final CommandDispatcher commandDispatcher;
    private final BotIdentity botIdentity;
    private final EventBus eventBus;
    private final PanelAccess access;
    private final PanelBroadcaster broadcaster;

    /**
     * Constructor
     *
     * @param commandDispatcher runs the chat commands
     * @param botIdentity the bot's name, used when the request names no user
     * @param eventBus gets the console commands
     * @param access the permission checks
     * @param broadcaster sends the permission notification
     */
    public ChatCommandActions(CommandDispatcher commandDispatcher, BotIdentity botIdentity, EventBus eventBus, PanelAccess access,
            PanelBroadcaster broadcaster) {
        this.commandDispatcher = commandDispatcher;
        this.botIdentity = botIdentity;
        this.eventBus = eventBus;
        this.access = access;
        this.broadcaster = broadcaster;
    }

    /**
     * Runs a chat command ({@code command}, or {@code command_sync} to wait for it), as the user the request names or as the bot
     *
     * @param request the request
     */
    public void command(PanelRequest request) {
        if (!BotState.isStarted()) {
            return;
        }

        String command = request.frame().has("command_sync") ? request.frame().getString("command_sync") : request.frame().getString("command");
        String username = request.frame().has("username") ? request.frame().getString("username") : this.botIdentity.getBotName();
        String uniqueID = request.id("query_id");

        if (command.charAt(0) == '!') {
            command = command.substring(1);
        }

        if (!this.access.command(request.user(), command, request.section())) {
            this.broadcaster.denied(request.session());
            return;
        }

        tv.phantombot.console.out.println("Panel command from " + userName(request) + " (" + username + "): " + command);

        if (!request.frame().has("command_sync")) {
            this.commandDispatcher.handleCommand(username, command);
        } else {
            this.commandDispatcher.handleCommandSync(username, command);
        }

        if (!uniqueID.isEmpty()) {
            request.ack(uniqueID);
        }
    }

    /**
     * Runs a console command ({@code console_command})
     *
     * @param request the request
     */
    public void consoleCommand(PanelRequest request) {
        if (!BotState.isStarted()) {
            return;
        }

        String command = request.id("message");
        String uniqueID = request.id("console_command");

        if (!this.access.section(request.user(), "consolecommands", true)) {
            this.broadcaster.denied(request.session());
            return;
        }

        tv.phantombot.console.out.println("Panel console command from " + userName(request) + ": " + command);

        this.eventBus.postAsync(new ConsoleInputEvent(command));

        if (!uniqueID.isEmpty()) {
            request.ack(uniqueID);
        }
    }

    private static String userName(PanelRequest request) {
        return request.user() == null ? "token" : request.user().getUsername();
    }
}
