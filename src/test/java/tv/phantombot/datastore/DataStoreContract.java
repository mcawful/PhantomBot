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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import tv.phantombot.datastore2.Datastore2;
import tv.phantombot.datastore2.TestDatastores;

/**
 * Checks the key-value store that scripts reach as {@code $.inidb}, on a real datastore
 * <p>
 * Each subclass names the datastore to load
 *
 * @author mcawful
 */
@Tag("database")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
abstract class DataStoreContract {

    private Datastore2 datastore2;
    private DataStore dataStore;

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
    }

    /**
     * Closes the datastore
     */
    @AfterAll
    void dispose() {
        this.datastore2.dispose();
    }

    /**
     * A value is stored, read, listed and removed again, and a table is made by its first write
     */
    @Test
    void storesReadsAndRemovesAValue() {
        assertFalse(this.dataStore.FileExists("basic"));
        this.dataStore.SetString("basic", "", "key", "value");

        assertTrue(this.dataStore.FileExists("basic"));
        assertTrue(this.dataStore.HasKey("basic", "", "key"));
        assertEquals("value", this.dataStore.GetString("basic", "", "key"));
        assertArrayEquals(new String[] { "key" }, this.dataStore.GetKeyList("basic", ""));

        this.dataStore.SetString("basic", "", "key", "changed");
        assertEquals("changed", this.dataStore.GetString("basic", "", "key"));

        this.dataStore.RemoveKey("basic", "", "key");
        assertFalse(this.dataStore.HasKey("basic", "", "key"));
        assertEquals("fallback", this.dataStore.GetString("basic", "", "key", "fallback"));
    }

    /**
     * The same key in two sections holds two values, and removing a section leaves the other
     */
    @Test
    void keepsSectionsApart() {
        this.dataStore.SetString("sections", "one", "key", "1");
        this.dataStore.SetString("sections", "two", "key", "2");

        assertEquals("1", this.dataStore.GetString("sections", "one", "key"));
        assertEquals("2", this.dataStore.GetString("sections", "two", "key"));

        this.dataStore.RemoveSection("sections", "one");
        assertFalse(this.dataStore.HasKey("sections", "one", "key"));
        assertEquals("2", this.dataStore.GetString("sections", "two", "key"));
    }

    /**
     * A batch sets new keys and replaces existing values
     */
    @Test
    void setsABatch() {
        this.dataStore.SetString("batch", "", "a", "old");
        this.dataStore.SetBatchString("batch", "", new String[] { "a", "b", "c" }, new String[] { "1", "2", "3" });

        assertEquals("1", this.dataStore.GetString("batch", "", "a"));
        assertEquals("2", this.dataStore.GetString("batch", "", "b"));
        assertEquals("3", this.dataStore.GetString("batch", "", "c"));
    }

    /**
     * A batch increase adds to existing values, starts missing keys at the amount, and ignores an amount that is not a number
     */
    @Test
    void increasesABatch() {
        this.dataStore.SetString("increase", "", "a", "5");
        this.dataStore.IncreaseBatchString("increase", "", new String[] { "a", "b" }, "3");

        assertEquals(8, this.dataStore.GetInteger("increase", "", "a"));
        assertEquals(3, this.dataStore.GetInteger("increase", "", "b"));

        this.dataStore.IncreaseBatchString("increase", "", new String[] { "a" }, "many");
        assertEquals(8, this.dataStore.GetInteger("increase", "", "a"));
    }

    /**
     * Batch increases from several threads at once all count, as the points of viewers given by timers and events do
     *
     * @throws Exception if a thread fails
     */
    @Test
    void countsBatchIncreasesFromManyThreads() throws Exception {
        String[] keys = new String[] { "alice", "bob" };
        this.dataStore.SetBatchString("concurrent", "", keys, new String[] { "0", "0" });
        ExecutorService threads = Executors.newFixedThreadPool(8);
        try {
            List<Callable<Void>> tasks = new ArrayList<>();
            for (int i = 0; i < 200; i++) {
                tasks.add(() -> {
                    this.dataStore.IncreaseBatchString("concurrent", "", keys, "1");
                    return null;
                });
            }

            for (Future<Void> future : threads.invokeAll(tasks, 2, TimeUnit.MINUTES)) {
                future.get();
            }
        } finally {
            threads.shutdownNow();
        }

        assertEquals(200, this.dataStore.GetInteger("concurrent", "", "alice"));
        assertEquals(200, this.dataStore.GetInteger("concurrent", "", "bob"));
    }

    /**
     * A safe change only happens when the stored value is the one the caller read, or there is none yet
     */
    @Test
    void changesALongOnlyFromTheValueRead() {
        assertTrue(this.dataStore.SafeChangeLong("safe", "", "key", 99, 10));
        assertEquals(10, this.dataStore.GetLong("safe", "", "key"));

        assertFalse(this.dataStore.SafeChangeLong("safe", "", "key", 9, 20));
        assertEquals(10, this.dataStore.GetLong("safe", "", "key"));

        assertTrue(this.dataStore.SafeChangeLong("safe", "", "key", 10, 20));
        assertEquals(20, this.dataStore.GetLong("safe", "", "key"));
    }

    /**
     * Single increases and decreases add to the stored number, and start a missing key at zero
     */
    @Test
    void increasesAndDecreasesOneValue() {
        this.dataStore.incr("counter", "points", 5);
        this.dataStore.incr("counter", "points", 5);
        this.dataStore.decr("counter", "points", 3);

        assertEquals(7, this.dataStore.GetInteger("counter", "", "points"));
    }

    /**
     * Increases and decreases of one value from many threads at once all count, for each kind of number
     *
     * @throws Exception if a thread fails
     */
    @Test
    void countsIncreasesOfOneValueFromManyThreads() throws Exception {
        ExecutorService threads = Executors.newFixedThreadPool(8);
        try {
            List<Callable<Void>> tasks = new ArrayList<>();
            for (int i = 0; i < 200; i++) {
                tasks.add(() -> {
                    this.dataStore.incr("counted", "int", 2);
                    this.dataStore.decr("counted", "int", 1);
                    this.dataStore.incrL("counted", "long", 1L);
                    this.dataStore.incrD("counted", "double", 0.5d);
                    this.dataStore.incrF("counted", "float", 1.0f);
                    return null;
                });
            }

            for (Future<Void> future : threads.invokeAll(tasks, 2, TimeUnit.MINUTES)) {
                future.get();
            }
        } finally {
            threads.shutdownNow();
        }

        assertEquals(200, this.dataStore.GetInteger("counted", "", "int"));
        assertEquals(200L, this.dataStore.GetLong("counted", "", "long"));
        assertEquals(100.0d, this.dataStore.GetDouble("counted", "", "double"));
        assertEquals(200.0f, this.dataStore.GetFloat("counted", "", "float"));
    }

    /**
     * A raw query runs with its replacements and returns the rows as text
     * <p>
     * The names are quoted, since H2 reads unquoted names in capitals and the tables are made in lowercase
     */
    @Test
    void runsARawQuery() {
        this.dataStore.SetString("raw", "", "x", "1");
        this.dataStore.SetString("raw", "", "y", "2");

        List<List<String>> rows = this.dataStore.query("SELECT \"variable\", \"value\" FROM \"phantombot_raw\" WHERE \"variable\" = ?",
                new String[] { "y" });

        assertEquals(List.of(List.of("y", "2")), rows);
        assertEquals(Arrays.asList("y", "2"), Arrays.asList(this.dataStore.executeSql(
                "SELECT \"variable\", \"value\" FROM \"phantombot_raw\" WHERE \"variable\" = ?", new String[] { "y" })[0]));
    }

    /**
     * Removing a table removes its values
     */
    @Test
    void removesATable() {
        this.dataStore.SetString("gone", "", "key", "value");
        this.dataStore.RemoveFile("gone");

        assertFalse(this.dataStore.FileExists("gone"));
        assertFalse(this.dataStore.HasKey("gone", "", "key"));
    }

    /**
     * The datastore answers a connection test
     */
    /**
     * Many threads setting the same new key at once all succeed, and the key is stored
     *
     * @throws Exception if a thread fails
     */
    @Test
    void setsTheSameNewKeyFromManyThreads() throws Exception {
        for (int round = 0; round < 20; round++) {
            String key = "key" + round;
            ExecutorService threads = Executors.newFixedThreadPool(8);
            try {
                List<Callable<Void>> tasks = new ArrayList<>();
                for (int i = 0; i < 8; i++) {
                    String value = Integer.toString(i);
                    tasks.add(() -> {
                        this.dataStore.SetString("samekey", "", key, value);
                        return null;
                    });
                }

                for (Future<Void> future : threads.invokeAll(tasks, 2, TimeUnit.MINUTES)) {
                    future.get();
                }
            } finally {
                threads.shutdownNow();
            }

            assertTrue(this.dataStore.HasKey("samekey", "", key));
        }
    }

    @Test
    void canConnect() {
        assertTrue(this.dataStore.CanConnect());
    }

    /**
     * A statement that fails throws the exception of jOOQ, which the bot and scripts catch, not the one Spring Boot would turn it
     * into
     */
    @Test
    void keepsTheExceptionsOfJooq() {
        assertThrows(org.jooq.exception.DataAccessException.class,
                () -> this.datastore2.dslContext().fetch("SELECT * FROM phantombot_nosuchtable"));
    }
}
