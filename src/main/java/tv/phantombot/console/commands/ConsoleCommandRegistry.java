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

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Component;

/**
 * Finds the {@link ConsoleCommand} for a command name, in any letter case
 *
 * @author mcawful
 */
@Component
public final class ConsoleCommandRegistry {

    private final Map<String, ConsoleCommand> commands;

    /**
     * Constructor
     *
     * @param commands every {@link ConsoleCommand}
     * @throws IllegalStateException if two commands have the same name
     */
    ConsoleCommandRegistry(List<ConsoleCommand> commands) {
        Map<String, ConsoleCommand> byName = new HashMap<>();
        for (ConsoleCommand command : commands) {
            for (String name : command.names()) {
                String key = name.toLowerCase(Locale.ROOT);
                if (byName.putIfAbsent(key, command) != null) {
                    throw new IllegalStateException("Two console commands are named " + key);
                }
            }
        }
        this.commands = Map.copyOf(byName);
    }

    /**
     * Finds the command with a name
     *
     * @param name the command name, in any letter case
     * @return the command; empty if there is none with this name
     */
    public Optional<ConsoleCommand> find(String name) {
        return Optional.ofNullable(this.commands.get(name.toLowerCase(Locale.ROOT)));
    }

    /**
     * Returns the names of all commands
     *
     * @return the names, in lower case
     */
    public Set<String> names() {
        return this.commands.keySet();
    }
}
