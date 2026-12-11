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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import tv.phantombot.datastore2.Datastore2;
import tv.phantombot.datastore2.TestDatastores;
import tv.phantombot.datastore2.TestDatastores.FailNext;

/**
 * Checks that a batch write of the key-value store which fails part way changes nothing and leaves the store usable, on a real
 * datastore
 * <p>
 * Each subclass names the datastore to load
 *
 * @author mcawful
 */
@Tag("database")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
abstract class DataStoreRollbackContract {

    private Datastore2 datastore2;
    private DataStore dataStore;
    private FailNext failNext;

    /**
     * Returns the {@code datastore} setting to load
     *
     * @return the setting, such as {@code H2Store2}
     */
    abstract String type();

    /**
     * Loads the datastore
     *
     * @throws Exception if it can not be loaded
     */
    @BeforeAll
    void load() throws Exception {
        this.datastore2 = TestDatastores.load(this.type());
        this.dataStore = DataStore.instance();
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
     * A batch increase whose new keys can not be added leaves the existing values as they were, and the next writes of the
     * same keys go through
     */
    @Test
    void failedIncreaseChangesNothing() {
        this.dataStore.SetString("rollback", "", "a", "5");
        // H2 adds the new keys with a merge, SQLite with an insert
        this.failNext.failNext("(insert|merge) into\\b.*phantombot_rollback[^A-Za-z]");

        assertThrows(RuntimeException.class, () -> this.dataStore.IncreaseBatchString("rollback", "", new String[] { "a", "b" }, "3"));

        assertEquals(5, this.dataStore.GetInteger("rollback", "", "a"));
        for (int i = 0; i < 40; i++) {
            this.dataStore.SetString("rollback", "", "a", Integer.toString(i));
        }
        assertEquals(39, this.dataStore.GetInteger("rollback", "", "a"));
    }
}
