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
package tv.phantombot.web.panel.user;

import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestInstance;

import tv.phantombot.config.CaselessProperties;
import tv.phantombot.datastore2.Datastore2;
import tv.phantombot.datastore2.TestDatastores;
import tv.phantombot.datastore2.TestDatastores.FailNext;
import tv.phantombot.web.passkeys.PanelSessionStore;
import tv.phantombot.web.passkeys.PasskeyStore;

/**
 * Loads a real datastore with the panel user service and the passkey store on it, for the tests of their writes
 * <p>
 * Each subclass names the datastore to load
 *
 * @author mcawful
 */
@Tag("database")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
abstract class PanelUserDatabase {

    Datastore2 datastore2;
    PanelUserRepository repository;
    PasskeyStore store;
    PanelUserService service;
    FailNext failNext;

    /**
     * Returns the {@code datastore} setting to load
     *
     * @return the setting, such as {@code H2Store2}
     */
    abstract String type();

    /**
     * Loads the datastore and builds the services on it
     *
     * @throws Exception if it can not be loaded
     */
    @BeforeAll
    void load() throws Exception {
        this.datastore2 = TestDatastores.load(this.type());
        PanelPermissionService permissions = mock(PanelPermissionService.class);
        this.repository = new PanelUserRepository(this.datastore2, new ConfigLogins(CaselessProperties.instance(), permissions));
        this.store = new PasskeyStore(this.datastore2, new PanelSessionStore(this.repository));
        this.service = new PanelUserService(this.repository, permissions, this.store);
        this.failNext = FailNext.install(this.datastore2);
    }

    /**
     * Makes nothing fail after each test
     */
    @AfterEach
    void clearFailure() {
        this.failNext.clear();
    }

    /**
     * Closes the datastore
     */
    @AfterAll
    void dispose() {
        this.datastore2.dispose();
    }

    /**
     * Creates a panel user with a passkey and a setup link
     *
     * @param username the user's name
     * @return the user as stored
     */
    PanelUser userWithCredentials(String username) {
        this.service.create(username, true);
        this.store.add("id-" + username, "credential-" + username, username, "public-key", "http://localhost:25000", 0L, "Key");
        this.store.replaceLink(username, "link-" + username, System.currentTimeMillis() + 60000L);
        return this.repository.findByName(username);
    }
}
