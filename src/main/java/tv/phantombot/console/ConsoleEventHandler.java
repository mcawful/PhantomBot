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
package tv.phantombot.console;

import java.util.Optional;

import net.engio.mbassy.listener.Handler;
import org.json.JSONException;
import org.springframework.stereotype.Component;
import tv.phantombot.app.BotState;
import tv.phantombot.app.PhantomBotApplication;
import tv.phantombot.console.commands.ConsoleCommand;
import tv.phantombot.console.commands.ConsoleCommandRegistry;
import tv.phantombot.event.Listener;
import tv.phantombot.event.console.ConsoleInputEvent;
import tv.phantombot.script.CommandDispatcher;
import tv.phantombot.twitch.BotIdentity;

/**
 * Runs what is typed on the bot's console or sent from the panel's Run Console Command page: a console command through
 * {@link ConsoleCommandRegistry}, anything else as a chat command
 */
@Component
public final class ConsoleEventHandler implements Listener {

    /**
     * Method that returns this instance.
     *
     * @return
     * @deprecated Inject {@link ConsoleEventHandler} with Spring instead; this method is kept for scripts and for code outside the application context
     */
    @Deprecated
    public static ConsoleEventHandler instance() {
        return PhantomBotApplication.getBean(ConsoleEventHandler.class);
    }

    private final BotIdentity botIdentity;
    private final CommandDispatcher commandDispatcher;
    private final ConsoleCommandRegistry consoleCommandRegistry;

    /**
     * Class constructor.
     *
     * @param botIdentity the {@link BotIdentity}
     * @param commandDispatcher the {@link CommandDispatcher}
     * @param consoleCommandRegistry the {@link ConsoleCommandRegistry}
     */
    private ConsoleEventHandler(BotIdentity botIdentity, CommandDispatcher commandDispatcher, ConsoleCommandRegistry consoleCommandRegistry) {
        this.botIdentity = botIdentity;
        this.commandDispatcher = commandDispatcher;
        this.consoleCommandRegistry = consoleCommandRegistry;
    }

    /**
     * Method that is triggered when the console event fires.
     *
     * @param event
     */
    @Handler
    public void onConsoleInput(ConsoleInputEvent event) throws JSONException {
        // The message said in the console.
        String message = event.getMessage();
        // Arguments of the message string.
        String arguments = "";
        // Split arguments of the message string.
        String[] argument = null;

        // If the message is null, or empty ignore everything below.
        if (message == null || message.isEmpty()) {
            return;
        }

        if (message.startsWith("!")) {
            message = message.substring(1);
        }

        // Check for arguments in the message string.
        if (message.contains(" ")) {
            String messageString = message;
            message = messageString.substring(0, messageString.indexOf(' '));
            arguments = messageString.substring(messageString.indexOf(' ') + 1);
            argument = arguments.split(" ");
        }

        Optional<ConsoleCommand> command = this.consoleCommandRegistry.find(message);
        if (command.isPresent()) {
            command.get().run(message, arguments, argument);
            return;
        }

        String botname;

        if (BotState.isStarted()) {
            if (this.botIdentity.getBotName() != null) {
                botname = this.botIdentity.getBotName();
            } else {
                botname = "__NOBOTNAME";
            }

            // Handle any other commands.
            this.commandDispatcher.handleCommand(botname, event.getMessage());
        }
    }
}
