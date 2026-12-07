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
 * Ends the bot's process
 * <p>
 * By convention, a nonzero status means the process ended abnormally (see {@link System#exit(int)}). The launch scripts restart
 * the bot on status 53, which {@link RestartRunner} uses
 *
 * @author mcawful
 */
public final class BotExit {

    private static final int EXIT_STATUS_OK = 0;
    private static final int EXIT_STATUS_ERROR = 1;

    private BotExit() {
    }

    /**
     * Ends the bot with status 0
     */
    public static void ok() {
        System.exit(EXIT_STATUS_OK);
    }

    /**
     * Ends the bot with status 1
     */
    public static void error() {
        System.exit(EXIT_STATUS_ERROR);
    }
}
