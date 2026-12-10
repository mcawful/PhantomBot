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
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

/**
 * Checks the order of the steps a bot takes when it starts and stops, by the text of its debug lines
 * <p>
 * The caller part of a debug line ({@code [method()@File.java:line]}) is left out, so the steps can move between classes
 *
 * @author mcawful
 */
class LifecycleOrderIT {

    /**
     * A debug line on the console: {@code [time] [DEBUG] [method()@File.java:line] text}
     */
    private static final Pattern DEBUG_LINE = Pattern.compile("^\\[[^\\]]*\\] \\[DEBUG\\] \\[[^\\]]*\\] (.*)$");

    /**
     * The steps of a bot with no channel and no Twitch login, from the first steps before the beans are created to the exit
     * <p>
     * The join steps (caches, EventSub) need a channel and a Twitch login, so they are checked by hand on a real bot
     */
    private static final List<String> STEPS = List.of(
            "Set uncaught exception handler",
            "Disable netty resolver warnings",
            "Init Datastore2",
            "Register ChannelJoinService EventBus",
            "Register ChatConnectionService EventBus",
            "Register ConsoleEventHandler EventBus",
            "Register RestartRunner EventBus",
            "Register ScriptEventManager EventBus",
            "Check and refresh User tokens",
            "Check and refresh App token",
            "Validate OAuths",
            "Schedule init",
            "Set exit handler",
            "Backup on boot",
            "Init input listener",
            "Check Panel Login",
            "Init Web Server",
            "Register NoAuth handler",
            "Register Setup handler",
            "Register Authenticated handler",
            "Register Panel handler",
            "Register OAuth handler",
            "Register WS Panel handler",
            "Register WS Remote handler",
            "Channel not set",
            "Send Shutdown event",
            "Run stop steps",
            "Kill scripts",
            "Shutdown HTTP server",
            "Close DB",
            "Save botlogin",
            "Kill ExecutorService");

    /**
     * The longest a stop may take; today's stop includes a 5 second wait for everything else to stop
     */
    private static final Duration STOP_TIME = Duration.ofSeconds(15);

    /**
     * Starts a bot with debug output on, stops it with {@code exit}, and compares its steps with {@link #STEPS}; the banner must come
     * before the datastore opens, and the stop must take less than {@link #STOP_TIME}
     *
     * @throws IOException if the bot does not start or stop
     * @throws InterruptedException if interrupted
     */
    @Test
    void startsAndStopsInOrder() throws IOException, InterruptedException {
        String console;
        try (ThrowawayBot bot = ThrowawayBot.start(Map.of("debugon", "true"))) {
            long start = System.nanoTime();
            assertEquals(0, bot.stop(), "Exit status");
            Duration stop = Duration.ofNanos(System.nanoTime() - start);
            assertTrue(stop.compareTo(STOP_TIME) < 0, "The bot took " + stop.toMillis() + " ms to stop");
            console = bot.console();
        }

        List<String> all = new ArrayList<>();
        for (String line : console.split("\\R")) {
            Matcher m = DEBUG_LINE.matcher(line);
            if (m.matches()) {
                all.add(m.group(1));
            }
        }
        // A step that repeats, such as the retry of "Channel not set", counts once, where it first happened
        List<String> steps = all.stream().filter(STEPS::contains).distinct().toList();
        assertEquals(STEPS, steps, "Steps; every debug line:\n" + String.join("\n", all));

        int banner = console.indexOf("Creator: mast3rplan");
        assertTrue(banner >= 0 && banner < console.indexOf("Init Datastore2"), "Banner before the datastore opens\n" + console);
    }
}
