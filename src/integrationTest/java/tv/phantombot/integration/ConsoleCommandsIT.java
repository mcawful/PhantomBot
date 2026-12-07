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
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Types console commands on a throwaway bot and checks what they print and do
 *
 * @author mcawful
 */
class ConsoleCommandsIT {

    private static ThrowawayBot bot;

    /**
     * Starts the bot all the tests share
     *
     * @throws IOException if the bot does not start
     * @throws InterruptedException if interrupted
     */
    @BeforeAll
    static void startBot() throws IOException, InterruptedException {
        bot = ThrowawayBot.start(Map.of());
    }

    /**
     * Stops the bot
     *
     * @throws IOException if the bot does not stop
     * @throws InterruptedException if interrupted
     */
    @AfterAll
    static void stopBot() throws IOException, InterruptedException {
        if (bot != null) {
            bot.close();
        }
    }

    /**
     * {@code botinfo} prints the system information, also with a leading {@code !} and in another letter case
     *
     * @throws IOException if the command does not answer
     * @throws InterruptedException if interrupted
     */
    @Test
    void botinfo() throws IOException, InterruptedException {
        assertTrue(bot.consoleCommand("botinfo", "OS Version:").contains("Java Version:"));
        assertTrue(bot.consoleCommand("!BotInfo", "OS Version:").contains("Java Version:"));
    }

    /**
     * A command the console does not know goes to the scripts as a chat command
     *
     * @throws IOException if the command does not answer
     * @throws InterruptedException if interrupted
     */
    @Test
    void unknownCommandGoesToTheScripts() throws IOException, InterruptedException {
        bot.consoleCommand("debugon", "[CONSOLE] Executing debugon");
        try {
            bot.consoleCommand("qaunknowncommand one two", "Dispatched event CommandEvent");
        } finally {
            bot.consoleCommand("debugoff", "[CONSOLE] Executing debugoff");
        }
    }

    /**
     * {@code paneluser} with only a subcommand prints the usage
     *
     * @throws IOException if the command does not answer
     * @throws InterruptedException if interrupted
     */
    @Test
    void paneluserWithoutAUserName() throws IOException, InterruptedException {
        assertTrue(bot.consoleCommand("paneluser add", "Usage: paneluser").contains("Invalid paneluser command"));
    }

    /**
     * {@code paneluser resetpermission} reports the edit and leaves an enabled user enabled, so the user can still sign in
     *
     * @throws IOException if a command does not answer or the request fails
     * @throws InterruptedException if interrupted
     */
    @Test
    void paneluserResetpermissionKeepsTheUserEnabled() throws IOException, InterruptedException {
        bot.consoleCommand("paneluser add qaconsoleuser", "Password for new user qaconsoleuser is:");
        // paneluser add creates the user disabled
        bot.consoleCommand("paneluser enable qaconsoleuser", "User successfully edited");
        String reset = bot.consoleCommand("paneluser resetpermission qaconsoleuser", "User successfully edited");
        assertFalse(reset.contains("New password"), reset);

        Matcher m = Pattern.compile("Password for new user qaconsoleuser is:\\R\\[[^\\]]*\\] (\\S+)").matcher(bot.console());
        assertTrue(m.find(), bot.consoleTail());
        String basic = Base64.getEncoder().encodeToString(("qaconsoleuser:" + ThrowawayBot.sha256(m.group(1))).getBytes(StandardCharsets.UTF_8));
        HttpResponse<Void> response = bot.client().send(HttpRequest.newBuilder(bot.uri("/panel/")).timeout(Duration.ofSeconds(10))
                .header("Authorization", "Basic " + basic).build(), HttpResponse.BodyHandlers.discarding());
        assertEquals(200, response.statusCode(), "Sign-in after resetpermission");
    }

    /**
     * A setup command reads its answer from the console and the bot exits once the setting is saved; with debug output on, the
     * answer is not written to the logs, while the command itself is
     *
     * @throws IOException if a command does not answer or the logs can not be read
     * @throws InterruptedException if interrupted
     */
    @Test
    void setupCommandReadsItsAnswerWithoutLoggingIt() throws IOException, InterruptedException {
        String key = "madeUpYouTubeKey123";
        try (ThrowawayBot setupBot = ThrowawayBot.start(Map.of())) {
            setupBot.consoleCommand("debugon", "[CONSOLE] Executing debugon");
            setupBot.consoleCommand("ytsetup", "Please enter the YouTube API key");
            setupBot.consoleCommand(key, "setup done");
            assertEquals(0, setupBot.stop());

            StringBuilder logs = new StringBuilder();
            try (Stream<Path> files = Files.walk(setupBot.folder().resolve("logs"))) {
                for (Path file : (Iterable<Path>) files.filter(Files::isRegularFile)::iterator) {
                    logs.append(Files.readString(file, StandardCharsets.UTF_8));
                }
            }
            assertTrue(logs.toString().contains("ytsetup"), "The command is in the input log");
            assertFalse(logs.toString().contains(key), "The answer is in a log");
        }
    }
}
