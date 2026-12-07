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
package tv.phantombot.app;

/**
 * Whether the bot has started and whether it is stopping
 * <p>
 * Read from any thread, including code that runs before Spring starts, such as the event bus
 *
 * @author mcawful
 */
public final class BotState {

    private static volatile boolean started = false;
    private static volatile boolean exiting = false;

    private BotState() {
    }

    /**
     * Indicates if the bot has finished starting: the datastore is open, the tokens are checked and the rest of the startup
     * is scheduled
     *
     * @return {@code true} once the bot has started
     */
    public static boolean isStarted() {
        return started;
    }

    /**
     * Records that the bot has started
     */
    public static void markStarted() {
        started = true;
    }

    /**
     * Indicates if the bot is stopping
     *
     * @return {@code true} once the shutdown event has been sent to the scripts
     */
    public static boolean isExiting() {
        return exiting;
    }

    /**
     * Records that the bot is stopping
     */
    public static void markExiting() {
        exiting = true;
    }
}
