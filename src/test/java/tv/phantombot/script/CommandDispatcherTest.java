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

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import tv.phantombot.event.command.CommandEvent;

/**
 * Checks how {@link CommandDispatcher} splits a command from its arguments, as {@code PhantomBot.handleCommand} did
 *
 * @author mcawful
 */
class CommandDispatcherTest {

    /**
     * The command ends at the first space; every other space stays in the arguments
     *
     * @param text the text after the prefix
     * @param command the expected command
     * @param arguments the expected arguments
     */
    @ParameterizedTest
    @CsvSource(value = {
        "points|points|''",
        "points add user 10|points|add user 10",
        "'say  two  spaces'|say|' two  spaces'",
        "'trailing '|trailing|''"
    }, delimiter = '|')
    void splitsAtTheFirstSpace(String text, String command, String arguments) {
        CommandEvent event = CommandDispatcher.toEvent("someuser", text);

        assertEquals("someuser", event.getSender());
        assertEquals(command, event.getCommand());
        assertEquals(arguments, event.getArguments());
    }
}
