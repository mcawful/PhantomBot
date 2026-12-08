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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.time.Duration;
import java.util.Map;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

/**
 * Checks how the bot's web server starts and how the bot ends: the port opens only once the bot is ready, a port in use ends the
 * bot with a message, and a restart from the panel ends it with the status the launch scripts restart on
 *
 * @author mcawful
 */
class WebServerLifecycleIT {

    private static final Duration EXIT_TIMEOUT = Duration.ofSeconds(30);
    private static final Duration START_TIMEOUT = Duration.ofSeconds(90);
    /**
     * The exit status the launch scripts restart the bot on
     */
    private static final int RESTART_STATUS = 53;

    /**
     * With its port in use, the bot says so, stops as it does on {@code exit} and ends with status 1
     *
     * @throws IOException if the bot can not be prepared or does not exit
     * @throws InterruptedException if interrupted
     */
    @Test
    void endsWhenThePortIsInUse() throws IOException, InterruptedException {
        try (ThrowawayBot bot = ThrowawayBot.prepare(Map.of()); ServerSocket taken = new ServerSocket(bot.port())) {
            bot.launch();
            assertEquals(1, bot.waitForExit(EXIT_TIMEOUT), "Exit status");
            String console = bot.console();
            assertTrue(console.contains("Port is already in use: " + bot.port()), "Port message\n" + bot.consoleTail());
            assertTrue(console.contains("Closing the database..."), "Database closed\n" + bot.consoleTail());
            assertTrue(console.contains(" is exiting."), "Exit line\n" + bot.consoleTail());
        }
    }

    /**
     * The port refuses connections until the bot has opened its database and starts its web server
     *
     * @throws IOException if the bot does not start
     * @throws InterruptedException if interrupted
     */
    @Test
    void opensThePortOnlyWhenReady() throws IOException, InterruptedException {
        try (ThrowawayBot bot = ThrowawayBot.prepare(Map.of("debugon", "true"))) {
            bot.launch();
            int refused = 0;
            long deadline = System.nanoTime() + START_TIMEOUT.toNanos();
            while (true) {
                assertTrue(System.nanoTime() < deadline, "The port did not open\n" + bot.consoleTail());
                assertTrue(bot.isRunning(), "The bot exited\n" + bot.consoleTail());
                try (Socket socket = new Socket()) {
                    socket.connect(new InetSocketAddress("127.0.0.1", bot.port()), 500);
                } catch (IOException ex) {
                    refused++;
                    Thread.sleep(50);
                    continue;
                }
                break;
            }
            String console = bot.console();
            assertTrue(refused > 0, "The port was open before the bot started");
            assertTrue(console.contains("Init Datastore2"), "Datastore before the port\n" + bot.consoleTail());
            assertTrue(console.contains("Init Web Server"), "Web server step before the port\n" + bot.consoleTail());
            assertEquals(0, bot.stop(), "Exit status");
        }
    }

    /**
     * A restart from the panel, with no restart command set and outside Docker, stops the bot as {@code exit} does and ends it
     * with {@link #RESTART_STATUS}
     *
     * @throws IOException if the bot does not start or does not exit
     * @throws InterruptedException if interrupted
     */
    @Test
    void restartsFromThePanel() throws IOException, InterruptedException {
        try (ThrowawayBot bot = ThrowawayBot.start(Map.of())) {
            try (PanelSocket admin = PanelSocket.open(bot, ThrowawayBot.WEBAUTH)) {
                admin.post(new JSONObject().put("socket_event", "restart-bot").put("script", "RestartRunner")
                        .put("args", new JSONObject().put("args", new JSONArray()).put("arguments", "")).put("section", "dashboard"));
                assertEquals(RESTART_STATUS, bot.waitForExit(EXIT_TIMEOUT), "Exit status");
            }
            String console = bot.console();
            assertTrue(console.contains("Closing the database..."), "Database closed\n" + bot.consoleTail());
            assertTrue(console.contains(" is exiting."), "Exit line\n" + bot.consoleTail());
        }
    }
}
