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
package tv.phantombot.script;

import org.springframework.stereotype.Component;

import tv.phantombot.event.EventBus;
import tv.phantombot.event.command.CommandEvent;

/**
 * Runs a command as a user, by sending a {@link CommandEvent} to the scripts
 *
 * @author mcawful
 */
@Component
public final class CommandDispatcher {

    private final EventBus eventBus;

    /**
     * Constructor
     *
     * @param eventBus the {@link EventBus}
     */
    CommandDispatcher(EventBus eventBus) {
        this.eventBus = eventBus;
    }

    /**
     * Sends the command to the scripts and returns at once
     *
     * @param username the user who runs the command
     * @param command the command without its prefix, followed by its arguments
     */
    public void handleCommand(String username, String command) {
        this.eventBus.postAsync(toEvent(username, command));
    }

    /**
     * Sends the command to the scripts and returns when they have handled it
     *
     * @param username the user who runs the command
     * @param command the command without its prefix, followed by its arguments
     */
    public void handleCommandSync(String username, String command) {
        this.eventBus.post(toEvent(username, command));
    }

    /**
     * Builds the event; the command ends at the first space, and the rest of the text is its arguments
     *
     * @param username the user who runs the command
     * @param command the command without its prefix, followed by its arguments
     * @return the event
     */
    static CommandEvent toEvent(String username, String command) {
        String arguments = "";

        /* Does the command have arguments? */
        if (command.contains(" ")) {
            String commandString = command;
            command = commandString.substring(0, commandString.indexOf(" "));
            arguments = commandString.substring(commandString.indexOf(" ") + 1);
        }

        return new CommandEvent(username, command, arguments);
    }
}
