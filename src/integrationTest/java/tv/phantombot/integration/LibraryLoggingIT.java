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
package tv.phantombot.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * Starts throwaway bots and checks what the libraries that log through SLF4J write
 *
 * @author mcawful
 */
class LibraryLoggingIT {

    /**
     * A line written for a library logger: the caller, then the logger name, such as {@code [warn()@X.java:1] [io.netty.Y] text}
     */
    private static final Pattern LIBRARY_LINE = Pattern.compile("\\] \\[(?:org|io|reactor|discord4j|com|net)\\.[\\w.$]+\\] ");

    /**
     * Returns the lines of every file in a folder of the bot's logs
     *
     * @param bot the bot
     * @param folder the folder under {@code logs}
     * @return the lines; empty if the folder does not exist
     * @throws IOException if a file can not be read
     */
    private static List<String> logLines(ThrowawayBot bot, String folder) throws IOException {
        Path path = bot.folder().resolve("logs").resolve(folder);
        List<String> lines = new ArrayList<>();
        if (Files.isDirectory(path)) {
            try (Stream<Path> files = Files.walk(path)) {
                for (Path file : (Iterable<Path>) files.filter(Files::isRegularFile)::iterator) {
                    lines.addAll(Files.readAllLines(file, StandardCharsets.UTF_8));
                }
            }
        }
        return lines;
    }

    /**
     * A bot that starts and stops normally writes no library lines to the warning and error logs, and no jOOQ banner
     *
     * @throws IOException if the bot does not start or stop
     * @throws InterruptedException if interrupted
     */
    @Test
    void normalStartWritesNoLibraryWarnings() throws IOException, InterruptedException {
        try (ThrowawayBot bot = ThrowawayBot.start(Map.of())) {
            assertEquals(0, bot.stop(), "Exit status");

            for (String folder : List.of("core-warnings", "core-error")) {
                List<String> library = logLines(bot, folder).stream().filter(l -> LIBRARY_LINE.matcher(l).find()).toList();
                assertEquals(List.of(), library, folder);
            }
            assertFalse(bot.console().contains("Thank you for using jOOQ"), bot.consoleTail());
            assertFalse(bot.console().contains("jOOQ tip of the day"), bot.consoleTail());
        }
    }

    /**
     * With debug output and library debug output on, jOOQ's statement log is still not written
     *
     * @throws IOException if the bot does not start or stop
     * @throws InterruptedException if interrupted
     */
    @Test
    void internalDebugWritesNoStatements() throws IOException, InterruptedException {
        try (ThrowawayBot bot = ThrowawayBot.start(Map.of("debugon", "true", "internaldebug", "true"))) {
            assertEquals(0, bot.stop(), "Exit status");

            String console = bot.console();
            String debugLog = String.join("\n", logLines(bot, "core-debug"));
            assertFalse(console.contains("Executing query"), "Console");
            assertFalse(debugLog.contains("Executing query"), "Debug log");
            assertFalse(console.contains("[org.jooq."), "Console");
            assertFalse(debugLog.contains("[org.jooq."), "Debug log");
        }
    }
}
