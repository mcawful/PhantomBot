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

/**
 * One or more console commands, found by {@link ConsoleCommandRegistry} by name
 *
 * @author mcawful
 */
public interface ConsoleCommand {

    /**
     * Returns the names of the commands, in lower case
     *
     * @return the names
     */
    List<String> names();

    /**
     * Runs a command
     *
     * @param message the command name as typed, without a leading {@code !}
     * @param arguments the text after the command name; empty if there is none
     * @param argument the text after the command name split at each space; {@code null} if there is no text after the name
     */
    void run(String message, String arguments, String[] argument);
}
