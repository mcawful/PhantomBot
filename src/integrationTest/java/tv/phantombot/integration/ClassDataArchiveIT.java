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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

/**
 * Checks that the bot makes its class data sharing archive in the background, and that the next start can use it
 *
 * @author mcawful
 */
class ClassDataArchiveIT {

    private static final String MADE_LINE = "Made the class data archive PhantomBot.jsa";
    /**
     * The check runs half a minute after startup; the dump of the short class list below takes a few seconds
     */
    private static final Duration MADE_TIMEOUT = Duration.ofSeconds(120);

    /**
     * Starts a bot with a class list, waits for the archive, then starts it again with {@code -Xshare:on}, which makes Java
     * refuse to start unless it can use the archive
     *
     * @throws IOException if the bot or a file fails
     * @throws InterruptedException if interrupted
     */
    @Test
    void makesAndUsesTheArchive() throws IOException, InterruptedException {
        try (ThrowawayBot bot = ThrowawayBot.prepare(Map.of())) {
            Path folder = bot.folder();
            Files.writeString(folder.resolve("PhantomBot.classlist"), "java/lang/Object\ntv/phantombot/PhantomBot\n", StandardCharsets.UTF_8);
            bot.start();

            long deadline = System.nanoTime() + MADE_TIMEOUT.toNanos();
            while (!bot.console().contains(MADE_LINE) && System.nanoTime() < deadline) {
                TimeUnit.MILLISECONDS.sleep(500);
            }
            assertTrue(bot.console().contains(MADE_LINE), "The archive was not made:\n" + bot.consoleTail());
            assertEquals(0, bot.stop(), "Exit status");
            assertTrue(Files.isRegularFile(folder.resolve("PhantomBot.jsa")), "The archive exists");
            assertTrue(Files.isWritable(folder.resolve("PhantomBot.jsa")), "The archive can be replaced");
            assertTrue(Files.isRegularFile(folder.resolve("PhantomBot.jsa.attempt")), "The attempt is recorded");
            assertFalse(Files.exists(folder.resolve("PhantomBot.jsa.tmp")), "The temporary file is gone");

            Files.writeString(folder.resolve("java.opt"), System.lineSeparator() + "-Xshare:on" + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.APPEND);
            bot.start();
            assertEquals(0, bot.stop(), "Exit status with -Xshare:on");
        }
    }
}
