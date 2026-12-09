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

import org.springframework.stereotype.Component;
import tv.phantombot.app.UncaughtExceptionHandler;
import tv.phantombot.event.EventBus;

/**
 * Starts reading commands from the console when the bot was started with {@code -Dinteractive}
 *
 * @author mcawful
 */
@Component
public final class ConsoleInputStarter {

    private final UncaughtExceptionHandler exceptionHandler;
    private final EventBus eventBus;

    /**
     * Constructor
     *
     * @param exceptionHandler the handler for exceptions nothing catches
     * @param eventBus gets the console lines
     */
    ConsoleInputStarter(UncaughtExceptionHandler exceptionHandler, EventBus eventBus) {
        this.exceptionHandler = exceptionHandler;
        this.eventBus = eventBus;
    }

    /**
     * Starts the {@link ConsoleInputListener} if the console is interactive
     */
    public void start() {
        /* check if the console is interactive */
        if (System.getProperty("interactive") != null) {
            tv.phantombot.console.debug.println("Init input listener");
            ConsoleInputListener consoleIL = new ConsoleInputListener(this.exceptionHandler, this.eventBus);
            /* Start the Console Input Listener */
            consoleIL.start();
        }
    }
}
