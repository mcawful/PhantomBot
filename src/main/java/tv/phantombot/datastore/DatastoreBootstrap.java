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

import org.springframework.stereotype.Component;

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

    /**
     * Constructor
     *
     * @param caselessProperties the {@link CaselessProperties}
     * @param datastoreSettings the {@link DatastoreSettings}
     */
    DatastoreBootstrap(CaselessProperties caselessProperties, DatastoreSettings datastoreSettings) {
        this.caselessProperties = caselessProperties;
        this.datastoreSettings = datastoreSettings;
    }

    /**
     * Opens the database
     * <p>
     * A bot with no {@code datastore} set and an old SQLite database with tables in it is switched to {@code SQLiteStore2} first
     */
    public void init() {
        if (!this.datastoreSettings.hasDatastore()
            && SqliteStore.hasDatabase(this.caselessProperties.getProperty("datastoreconfig", ""))
            && SqliteStore.isAvailable(this.caselessProperties.getProperty("datastoreconfig", ""))
            && SqliteStore.instance().GetFileList().length > 0) {
                tv.phantombot.console.debug.println("Switch to SQLiteStore2");
            Transaction t = this.caselessProperties.startTransaction(CaselessProperties.Transaction.PRIORITY_MAX);
            t.setProperty("datastore", "SQLiteStore2");
            t.commit();
        }

        /* Load the datastore */
        tv.phantombot.console.debug.println("Init Datastore2");
        Datastore2.init();
    }
}
