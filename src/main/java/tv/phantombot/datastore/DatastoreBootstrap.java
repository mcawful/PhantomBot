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

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.sqlite.SQLiteDataSource;

import tv.phantombot.config.CaselessProperties;
import tv.phantombot.config.CaselessProperties.Transaction;
import tv.phantombot.datastore2.Datastore2;

/**
 * Opens the database when the bot starts
 *
 * @author mcawful
 */
@Component
public final class DatastoreBootstrap {

    private final CaselessProperties caselessProperties;
    private final DatastoreSettings datastoreSettings;
    private final ObjectProvider<Datastore2> datastore2Provider;
    private final ObjectProvider<SchemaInitializer> schemaInitializerProvider;

    /**
     * Constructor
     *
     * @param caselessProperties the {@link CaselessProperties}
     * @param datastoreSettings the {@link DatastoreSettings}
     * @param datastore2Provider loads the datastore
     * @param schemaInitializerProvider creates the tables of the bot
     */
    DatastoreBootstrap(CaselessProperties caselessProperties, DatastoreSettings datastoreSettings,
            ObjectProvider<Datastore2> datastore2Provider, ObjectProvider<SchemaInitializer> schemaInitializerProvider) {
        this.caselessProperties = caselessProperties;
        this.datastoreSettings = datastoreSettings;
        this.datastore2Provider = datastore2Provider;
        this.schemaInitializerProvider = schemaInitializerProvider;
    }

    /**
     * Opens the database and creates the tables of the bot that are missing
     * <p>
     * A bot with no {@code datastore} set and an old SQLite database with tables in it is switched to {@code SQLiteStore2} first
     */
    public void init() {
        if (!this.datastoreSettings.hasDatastore()
            && hasOldSqliteTables(Paths.get("."), this.caselessProperties.getProperty("datastoreconfig", ""))) {
            tv.phantombot.console.debug.println("Switch to SQLiteStore2");
            Transaction t = this.caselessProperties.startTransaction(CaselessProperties.Transaction.PRIORITY_MAX);
            t.setProperty("datastore", "SQLiteStore2");
            t.commit();
        }

        /* Load the datastore */
        tv.phantombot.console.debug.println("Init Datastore2");
        this.datastore2Provider.getObject();
        this.schemaInitializerProvider.getObject();
    }

    /**
     * Checks for the SQLite database of a bot set up before the {@code datastore} setting existed
     * <p>
     * The database is the file named by the {@code dbname=} line of the config file ({@code sqlite3config.txt} unless
     * {@code datastoreconfig} names another), {@code config/phantombot.db} by default. It counts if it has a table whose
     * name starts with {@code phantombot_}. The file is only read
     *
     * @param folder the bot folder
     * @param configFile the value of {@code datastoreconfig}; empty for {@code sqlite3config.txt}
     * @return {@code true} if the database exists and has tables of the bot
     */
    static boolean hasOldSqliteTables(Path folder, String configFile) {
        Path config = folder.resolve(configFile.isEmpty() ? "sqlite3config.txt" : configFile);
        String dbname = "config/phantombot.db";

        if (Files.exists(config)) {
            try {
                for (String line : Files.readAllLines(config, Charset.defaultCharset())) {
                    if (line.startsWith("dbname=") && line.length() > 8) {
                        dbname = line.substring(7);
                    }
                }
            } catch (IOException ex) {
                tv.phantombot.console.err.printStackTrace(ex);
            }
        }

        Path database = folder.resolve(dbname);

        if (!Files.exists(database, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }

        SQLiteDataSource dataSource = new SQLiteDataSource();
        dataSource.setUrl("jdbc:sqlite:" + database.toString().replace('\\', '/'));

        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement();
                ResultSet rs = statement.executeQuery("SELECT name FROM sqlite_master WHERE type='table' AND name LIKE 'phantombot_%';")) {
            return rs.next();
        } catch (SQLException | UnsatisfiedLinkError ex) {
            tv.phantombot.console.debug.printStackTrace(ex);
            tv.phantombot.console.warn.println("An SQLite database exists at " + database + " but could not be read, so it is not used");
            return false;
        }
    }
}
