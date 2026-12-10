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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Stores, reads, lists and removes values through the panel socket on each file datastore, checks that the read-only token can
 * not write, and that the values are still there after the bot is stopped and started again. Also checks that a bot whose datastore
 * can not be loaded exits instead of starting
 *
 * @author mcawful
 */
class DatastoreIT {

    private static final String TABLE = "integrationtest";
    private static final Duration REPLY = Duration.ofSeconds(10);

    private static JSONObject update(String id, String key, String value) {
        return new JSONObject().put("dbupdate", id).put("update", new JSONObject().put("table", TABLE).put("key", key).put("value", value));
    }

    private static JSONObject query(String id, String key) {
        return new JSONObject().put("dbquery", id).put("query", new JSONObject().put("table", TABLE).put("key", key));
    }

    private static JSONObject keys(String id) {
        return new JSONObject().put("dbkeys", id).put("query", new JSONObject().put("table", TABLE));
    }

    private static JSONObject delete(String id, String key) {
        return new JSONObject().put("dbdelkey", id).put("delkey", new JSONObject().put("table", TABLE).put("key", key));
    }

    private static JSONObject reply(PanelSocket panel, JSONObject frame, String id) throws IOException, InterruptedException {
        JSONObject answer = panel.send(frame, REPLY);
        assertNotNull(answer, "No reply to " + frame);
        assertEquals(id, answer.getString("query_id"), "Reply to " + frame);
        return answer;
    }

    private static String value(PanelSocket panel, String key) throws IOException, InterruptedException {
        JSONObject results = reply(panel, query("q-" + key, key), "q-" + key).getJSONObject("results");
        return results.isNull("value") ? null : results.getString("value");
    }

    private static Set<String> keyNames(PanelSocket panel) throws IOException, InterruptedException {
        JSONArray rows = reply(panel, keys("keys"), "keys").getJSONArray("results");
        Set<String> names = new TreeSet<>();
        for (int i = 0; i < rows.length(); i++) {
            names.add(rows.getJSONObject(i).getString("key"));
        }
        return names;
    }

    /**
     * Runs the checks on one datastore
     *
     * @param datastore the {@code datastore} setting
     * @param file the database file the datastore writes in the config folder
     * @throws IOException if the bot or a request fails
     * @throws InterruptedException if interrupted
     */
    @ParameterizedTest(name = "{0}")
    @CsvSource({ "H2Store2, phantombot.h2.mv.db", "SQLiteStore2, phantombot.db" })
    void storesValues(String datastore, String file) throws IOException, InterruptedException {
        try (ThrowawayBot bot = ThrowawayBot.start(Map.of("datastore", datastore))) {
            try (PanelSocket panel = PanelSocket.open(bot, ThrowawayBot.WEBAUTH)) {
                reply(panel, update("u1", "greeting", "hello"), "u1");
                reply(panel, update("u2", "second", "two words, with \"quotes\""), "u2");
                assertEquals("hello", value(panel, "greeting"));
                assertEquals("two words, with \"quotes\"", value(panel, "second"));
                assertNull(value(panel, "missing"));
                assertEquals(Set.of("greeting", "second"), keyNames(panel));

                try (PanelSocket readOnly = PanelSocket.open(bot, ThrowawayBot.WEBAUTHRO)) {
                    assertNull(readOnly.send(update("ro", "greeting", "changed"), Duration.ofSeconds(2)), "The read-only token was answered");
                }
                assertEquals("hello", value(panel, "greeting"), "The read-only token changed a value");

                reply(panel, delete("d1", "second"), "d1");
                assertEquals(Set.of("greeting"), keyNames(panel));
            }

            assertEquals(0, bot.stop(), "Exit status");
            assertTrue(Files.isRegularFile(bot.folder().resolve("config").resolve(file)), "The " + datastore + " file " + file + " exists");

            bot.start();
            try (PanelSocket panel = PanelSocket.open(bot, ThrowawayBot.WEBAUTH)) {
                assertEquals("hello", value(panel, "greeting"), "The value after a restart");
                assertEquals(Set.of("greeting"), keyNames(panel), "The keys after a restart");
            }
        }
    }

    /**
     * Writes from several panel sockets at once all reach the datastore
     *
     * @param datastore the {@code datastore} setting
     * @throws Exception if the bot or a request fails
     */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = { "H2Store2", "SQLiteStore2" })
    void keepsWritesFromManySockets(String datastore) throws Exception {
        int sockets = 4;
        int writes = 25;
        try (ThrowawayBot bot = ThrowawayBot.start(Map.of("datastore", datastore))) {
            // The shared key exists before the sockets write it: two first writes of one key at the same moment fail on H2
            try (PanelSocket panel = PanelSocket.open(bot, ThrowawayBot.WEBAUTH)) {
                reply(panel, update("first", "shared", "first"), "first");
            }
            ExecutorService threads = Executors.newFixedThreadPool(sockets);
            try {
                List<Future<Void>> results = new ArrayList<>();
                for (int s = 0; s < sockets; s++) {
                    final int socket = s;
                    results.add(threads.submit(() -> {
                        try (PanelSocket panel = PanelSocket.open(bot, ThrowawayBot.WEBAUTH)) {
                            for (int w = 0; w < writes; w++) {
                                String id = "s" + socket + "w" + w;
                                // Other sockets' writes can bring notifications in between, so the replies are waited for by ID
                                panel.post(update(id, "key-" + socket + "-" + w, id));
                                assertNotNull(panel.waitFor(id, REPLY), "No reply to " + id);
                                panel.post(update(id + "x", "shared", id));
                                assertNotNull(panel.waitFor(id + "x", REPLY), "No reply to " + id + "x");
                            }
                        }
                        return null;
                    }));
                }
                for (Future<Void> result : results) {
                    result.get(2, TimeUnit.MINUTES);
                }
            } finally {
                threads.shutdownNow();
            }

            try (PanelSocket panel = PanelSocket.open(bot, ThrowawayBot.WEBAUTH)) {
                Set<String> names = keyNames(panel);
                assertEquals(sockets * writes + 1, names.size(), "The keys written");
                for (int s = 0; s < sockets; s++) {
                    assertEquals("s" + s + "w" + (writes - 1), value(panel, "key-" + s + "-" + (writes - 1)));
                }
                assertTrue(value(panel, "shared").endsWith("w" + (writes - 1)), "The last write of the shared key");
            }
        }
    }

    /**
     * A bot whose datastore driver does not exist says so and exits with status 1
     */
    @Test
    void exitsWhenTheDatastoreCanNotBeLoaded() {
        IOException ex = assertThrows(IOException.class, () -> ThrowawayBot.start(Map.of("datastore", "NoSuchStore")).close());
        assertTrue(ex.getMessage().startsWith("The bot exited with 1 while starting"), ex.getMessage());
        assertTrue(ex.getMessage().contains("The datastore NoSuchStore could not be loaded, so the bot can not start"), ex.getMessage());
    }
}
