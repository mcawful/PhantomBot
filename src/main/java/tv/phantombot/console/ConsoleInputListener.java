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

import tv.phantombot.event.EventBus;
import tv.phantombot.event.console.ConsoleInputEvent;

/**
 * Reads console input lines and posts each one as a {@link ConsoleInputEvent}, handled on this thread so that a command that asks
 * questions on the console reads the answers itself
 */
public class ConsoleInputListener extends Thread {

    private final Thread.UncaughtExceptionHandler exceptionHandler;
    private final EventBus eventBus;

    /**
     * Constructor
     *
     * @param exceptionHandler the handler for exceptions nothing catches, set as the default when the thread starts
     * @param eventBus gets each line as a {@link ConsoleInputEvent}
     */
    public ConsoleInputListener(Thread.UncaughtExceptionHandler exceptionHandler, EventBus eventBus) {
        this.exceptionHandler = exceptionHandler;
        this.eventBus = eventBus;
    }

    /**
     * Reads lines until the end of the input
     */
    @Override
    public void run() {
        Thread.setDefaultUncaughtExceptionHandler(this.exceptionHandler);
        Thread.currentThread().setName("ConsoleInputListener::runner");

        while (true) {
            String msg = tv.phantombot.console.in.readLine();
            if (msg == null) {
                tv.phantombot.console.debug.println("Console input ended");
                return;
            }

            if (msg.isEmpty()) {
                continue;
            }
            this.eventBus.post(new ConsoleInputEvent(msg));
        }
    }
}
