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
package tv.phantombot.datastore;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;

/**
 * Checks how {@link DatastoreBootstrap} finds the SQLite database of a bot set up before {@code datastore} existed
 *
 * @author mcawful
 */
class DatastoreBootstrapTest {

    @TempDir
    Path folder;

    /**
     * Creates an SQLite database with the given tables
     *
     * @param file the database file
     * @param tables the names of the tables to create
     * @throws SQLException if the database can not be written
     * @throws IOException if the folder can not be created
     */
    private static void createDatabase(Path file, String... tables) throws SQLException, IOException {
        Files.createDirectories(file.getParent());
        SQLiteDataSource dataSource = new SQLiteDataSource();
        dataSource.setUrl("jdbc:sqlite:" + file.toString().replace('\\', '/'));

        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA journal_mode=WAL;");
            for (String table : tables) {
                statement.execute("CREATE TABLE " + table + " (section TEXT, variable TEXT, value TEXT);");
            }
        }
    }

    /**
     * A database at the default place with a {@code phantombot_} table is found
     *
     * @throws Exception if the database can not be written
     */
    @Test
    void findsTablesAtTheDefaultPlace() throws Exception {
        createDatabase(this.folder.resolve("config/phantombot.db"), "phantombot_settings");

        assertTrue(DatastoreBootstrap.hasOldSqliteTables(this.folder, ""));
    }

    /**
     * Checking does not change the database file
     *
     * @throws Exception if the database can not be written or read
     */
    @Test
    void doesNotChangeTheDatabase() throws Exception {
        Path file = this.folder.resolve("config/phantombot.db");
        createDatabase(file, "phantombot_settings");
        byte[] before = Files.readAllBytes(file);

        assertTrue(DatastoreBootstrap.hasOldSqliteTables(this.folder, ""));
        assertArrayEquals(before, Files.readAllBytes(file));
    }

    /**
     * A database with no {@code phantombot_} table is not used
     *
     * @throws Exception if the database can not be written
     */
    @Test
    void ignoresDatabaseWithoutBotTables() throws Exception {
        createDatabase(this.folder.resolve("config/phantombot.db"), "other");

        assertFalse(DatastoreBootstrap.hasOldSqliteTables(this.folder, ""));
    }

    /**
     * No database file means nothing is found, and no file is created
     */
    @Test
    void noDatabaseFile() {
        assertFalse(DatastoreBootstrap.hasOldSqliteTables(this.folder, ""));
        assertFalse(Files.exists(this.folder.resolve("config/phantombot.db")));
    }

    /**
     * The database named by {@code dbname=} in {@code sqlite3config.txt} is the one checked
     *
     * @throws Exception if a file can not be written
     */
    @Test
    void readsTheDatabaseNameFromTheDefaultConfigFile() throws Exception {
        createDatabase(this.folder.resolve("config/phantombot.db"), "other");
        createDatabase(this.folder.resolve("data/old.db"), "phantombot_points");
        Files.writeString(this.folder.resolve("sqlite3config.txt"), "cachesize=-1000\r\ndbname=data/old.db\r\n", StandardCharsets.UTF_8);

        assertTrue(DatastoreBootstrap.hasOldSqliteTables(this.folder, ""));
    }

    /**
     * {@code datastoreconfig} names a different config file
     *
     * @throws Exception if a file can not be written
     */
    @Test
    void readsTheConfigFileNamedByTheSetting() throws Exception {
        createDatabase(this.folder.resolve("data/old.db"), "phantombot_points");
        Files.writeString(this.folder.resolve("mysqlite.txt"), "dbname=data/old.db\n", StandardCharsets.UTF_8);

        assertTrue(DatastoreBootstrap.hasOldSqliteTables(this.folder, "mysqlite.txt"));
        assertFalse(DatastoreBootstrap.hasOldSqliteTables(this.folder, ""));
    }

    /**
     * A file that is not an SQLite database is not used
     *
     * @throws Exception if the file can not be written
     */
    @Test
    void ignoresAFileThatIsNotADatabase() throws Exception {
        Files.createDirectories(this.folder.resolve("config"));
        Files.writeString(this.folder.resolve("config/phantombot.db"), "not a database", StandardCharsets.UTF_8);

        assertFalse(DatastoreBootstrap.hasOldSqliteTables(this.folder, ""));
    }
}
