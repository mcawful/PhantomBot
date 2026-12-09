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

import jakarta.annotation.PostConstruct;
import tv.phantombot.datastore2.Datastore2;
import tv.phantombot.datastore2.meta.TableVersion;
import tv.phantombot.web.panel.user.PanelUserTable;
import tv.phantombot.web.passkeys.PanelPasskeySetupTable;
import tv.phantombot.web.passkeys.PanelPasskeyTable;

/**
 * Creates the tables of the bot that are missing, once the datastore is loaded
 * <p>
 * The table versions come first, since the other tables record their version there
 *
 * @author mcawful
 */
@Component
public final class SchemaInitializer {

    private final Datastore2 datastore2;
    private final DataStore dataStore;

    /**
     * Constructor
     *
     * @param datastore2 the datastore
     * @param dataStore the {@link DataStore}
     */
    SchemaInitializer(Datastore2 datastore2, DataStore dataStore) {
        this.datastore2 = datastore2;
        this.dataStore = dataStore;
    }

    /**
     * Creates the missing tables
     */
    @PostConstruct
    void createTables() {
        TableVersion.instance().createIfMissing(this.datastore2);
        PanelUserTable.instance().createIfMissing(this.datastore2, this.dataStore);
        PanelPasskeyTable.instance().createIfMissing(this.datastore2);
        PanelPasskeySetupTable.instance().createIfMissing(this.datastore2);
    }
}
