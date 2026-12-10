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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Duration;
import java.util.Arrays;
import java.util.Map;
import java.util.Properties;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Checks the ways a bot takes over data from an older database: an H2 file of an older format is upgraded with the old H2 in
 * {@code lib.extra/}, a bot set up before the {@code datastore} setting existed is switched to its SQLite file, and
 * {@code convertdb} copies the tables of another datastore
 *
 * @author mcawful
 */
class DatastoreMigrationIT {

    private static final String TABLE = "integrationtest";
    private static final Duration REPLY = Duration.ofSeconds(10);
    private static final String CREATE = "CREATE TABLE \"phantombot_" + TABLE + "\" (\"section\" VARCHAR(255) NOT NULL DEFAULT '', "
            + "\"variable\" VARCHAR(255) NOT NULL, \"value\" CLOB, PRIMARY KEY (\"section\", \"variable\"))";
    private static final String INSERT = "INSERT INTO \"phantombot_" + TABLE + "\" (\"section\", \"variable\", \"value\") VALUES ('', 'greeting', 'from the old database')";

    private static String value(PanelSocket panel, String key) throws IOException, InterruptedException {
        JSONObject answer = panel.send(new JSONObject().put("dbquery", "q").put("query", new JSONObject().put("table", TABLE).put("key", key)), REPLY);
        assertNotNull(answer, "No reply to the query of " + key);
        JSONObject results = answer.getJSONObject("results");
        return results.isNull("value") ? null : results.getString("value");
    }

    private static void update(PanelSocket panel, String key, String value) throws IOException, InterruptedException {
        assertNotNull(panel.send(new JSONObject().put("dbupdate", "u").put("update",
                new JSONObject().put("table", TABLE).put("key", key).put("value", value)), REPLY), "No reply to the update of " + key);
    }

    /**
     * An H2 file made by an older H2 is saved to {@code dbbackup/}, upgraded to the current format, and keeps its data
     *
     * @param version the old H2 version, as in the name of its jar in {@code lib.extra/}
     * @param format the file format that version writes
     * @throws Exception if the bot, the old database or a request fails
     */
    @ParameterizedTest(name = "H2 {0}")
    @CsvSource({ "2.1.214, 2", "1.4.200, 1" })
    void upgradesAnOldH2File(String version, int format) throws Exception {
        try (ThrowawayBot bot = ThrowawayBot.prepare(Map.of("datastore", "H2Store2"))) {
            Path database = bot.folder().resolve("config").resolve("phantombot.h2");
            Path jar = Arrays.stream(System.getProperty("phantombot.libextra").split(File.pathSeparator)).map(Paths::get)
                    .filter(p -> p.getFileName().toString().equals("h2-" + version + ".jar")).findFirst().orElseThrow();
            try (URLClassLoader loader = URLClassLoader.newInstance(new URL[] { jar.toUri().toURL() }, ClassLoader.getPlatformClassLoader())) {
                Driver driver = (Driver) Class.forName("org.h2.Driver", true, loader).getConstructor().newInstance();
                Properties login = new Properties();
                login.put("user", "");
                login.put("password", "");
                try (Connection connection = driver.connect("jdbc:h2:" + database.toAbsolutePath(), login);
                        Statement statement = connection.createStatement()) {
                    statement.execute(CREATE);
                    statement.execute(INSERT);
                }
            }
            Path file = bot.folder().resolve("config").resolve("phantombot.h2.mv.db");
            assertTrue(Files.readString(file, StandardCharsets.ISO_8859_1).lines().findFirst().orElseThrow().contains(",format:" + format + ","),
                    "The old H2 wrote format " + format);

            bot.start();
            try (PanelSocket panel = PanelSocket.open(bot, ThrowawayBot.WEBAUTH)) {
                assertEquals("from the old database", value(panel, "greeting"));
            }

            // The bot holds the file open, and Windows does not let another process read it
            assertEquals(0, bot.stop(), "Exit status");
            assertTrue(Files.isRegularFile(bot.folder().resolve("dbbackup").resolve("phantombot.h2.mv.db")), "The old file was saved");
            assertTrue(Files.readString(file, StandardCharsets.ISO_8859_1).lines().findFirst().orElseThrow().contains(",format:3,"),
                    "The file was upgraded to format 3");
        }
    }

    /**
     * A bot with no {@code datastore} setting and an SQLite file with tables of the bot, as made before the setting existed, is
     * switched to SQLite and keeps its data
     *
     * @throws Exception if the bot, the old database or a request fails
     */
    @Test
    void switchesAnOldBotToItsSqliteFile() throws Exception {
        try (ThrowawayBot bot = ThrowawayBot.prepare(Map.of())) {
            Path database = bot.folder().resolve("config").resolve("phantombot.db");
            try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath());
                    Statement statement = connection.createStatement()) {
                statement.execute(CREATE.replace("CLOB", "TEXT"));
                statement.execute(INSERT);
            }

            bot.start();
            try (PanelSocket panel = PanelSocket.open(bot, ThrowawayBot.WEBAUTH)) {
                assertEquals("from the old database", value(panel, "greeting"));
            }

            assertEquals(0, bot.stop(), "Exit status");
            assertTrue(Files.readAllLines(bot.folder().resolve("config").resolve("botlogin.txt"), StandardCharsets.UTF_8)
                    .contains("datastore=SQLiteStore2"), "The bot was switched to SQLite");
        }
    }

    /**
     * {@code convertdb} copies the tables of an H2 file into a bot that now uses SQLite
     *
     * @throws Exception if the bot or a request fails
     */
    @Test
    void convertsAnH2FileToSqlite() throws Exception {
        try (ThrowawayBot bot = ThrowawayBot.start(Map.of("datastore", "H2Store2"))) {
            try (PanelSocket panel = PanelSocket.open(bot, ThrowawayBot.WEBAUTH)) {
                update(panel, "greeting", "from H2");
            }
            assertEquals(0, bot.stop(), "Exit status");

            bot.setProperty("datastore", "SQLiteStore2");
            bot.start();
            try (PanelSocket panel = PanelSocket.open(bot, ThrowawayBot.WEBAUTH)) {
                assertNull(value(panel, "greeting"), "A new SQLite file is empty");
            }

            bot.consoleCommand("convertdb h2", "[convertdb] Conversion complete...");
            assertEquals(0, bot.stop(), "Exit status");

            bot.start();
            try (PanelSocket panel = PanelSocket.open(bot, ThrowawayBot.WEBAUTH)) {
                assertEquals("from H2", value(panel, "greeting"), "The value after the conversion and a restart");
            }
        }
    }
}
