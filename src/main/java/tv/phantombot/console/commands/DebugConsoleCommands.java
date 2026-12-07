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

import org.springframework.stereotype.Component;
import tv.phantombot.app.BotExit;
import tv.phantombot.app.RuntimeFlags;
import tv.phantombot.util.Reflect;

/**
 * Console commands for debug output, dumps and shutting down
 *
 * @author mcawful
 */
@Component
final class DebugConsoleCommands implements ConsoleCommand {

    /**
     * The commands this bean runs
     */
    static final List<String> NAMES = List.of("debugon", "debugoff", "debuglog", "exit", "dumpheap", "dumpthreads");

    /**
     * Constructor
     */
    DebugConsoleCommands() {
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
         * @consolecommand debugon - Enables debug mode.
         */
        if (message.equalsIgnoreCase("debugon")) {
            tv.phantombot.console.out.println("[CONSOLE] Executing debugon: Enable Debug Mode");

            RuntimeFlags.setDebugging(true);
            return;
        }

        /**
         * @consolecommand debugoff - Disables debug mode.
         */
        if (message.equalsIgnoreCase("debugoff")) {
            tv.phantombot.console.out.println("[CONSOLE] Executing debugoff: Disable Debug Mode");

            RuntimeFlags.setDebuggingLogOnly(false);
            return;
        }

        /**
         * @consolecommand debuglog - Prints all debug lines to a file.
         */
        if (message.equalsIgnoreCase("debuglog")) {
            tv.phantombot.console.out.println("[CONSOLE] Executing debuglog: Enable Debug Mode - Log Only");

            RuntimeFlags.setDebuggingLogOnly(true);
            return;
        }

        /**
         * @consolecommand exit - Shuts down the bot.
         */
        if (message.equalsIgnoreCase("exit")) {
            tv.phantombot.console.out.println("[CONSOLE] Executing exit");

            BotExit.ok();
            return;
        }

        /**
         * @consolecommand dumpheap - Creates a heap dump
         */
        if (message.equalsIgnoreCase("dumpheap")) {
            Reflect.dumpHeap();
            tv.phantombot.console.out.println("Heap Dump Completed");
            return;
        }

        /**
         * @consolecommand dumpthreads - Creates a thread dump
         */
        if (message.equalsIgnoreCase("dumpthreads")) {
            Reflect.dumpThreads();
            tv.phantombot.console.out.println("Thread Dump Completed");
            return;
        }
    }
}
