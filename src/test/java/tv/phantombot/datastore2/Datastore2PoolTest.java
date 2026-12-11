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
package tv.phantombot.datastore2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.PrintWriter;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.SQLTransientConnectionException;
import java.sql.Statement;
import java.util.concurrent.atomic.AtomicInteger;

import javax.sql.ConnectionPoolDataSource;
import javax.sql.PooledConnection;

import org.h2.jdbcx.JdbcDataSource;
import org.jooq.DataType;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.jooq.impl.SQLDataType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteConfig;
import org.sqlite.javax.SQLiteConnectionPoolDataSource;

/**
 * Checks the connection pool that {@link Datastore2#init(ConnectionPoolDataSource, int, int, SQLDialect)} gives a driver, as
 * the drivers and custom drivers rely on it
 *
 * @author mcawful
 */
class Datastore2PoolTest {

    /**
     * A driver over a data source of the test, which counts its calls to {@link #prepareConnection(Connection)}
     */
    private static final class TestStore extends Datastore2 {

        private final AtomicInteger prepared = new AtomicInteger();

        TestStore(ConnectionPoolDataSource dataSource, int maxConnections, int timeout, SQLDialect dialect) {
            this.init(dataSource, maxConnections, timeout, dialect);
        }

        @Override
        protected void prepareConnection(Connection connection) {
            this.prepared.incrementAndGet();
        }

        @Override
        public DataType<String> longTextDataType() {
            return SQLDataType.CLOB;
        }
    }

    /**
     * An in-memory H2 database, kept until the JVM ends
     *
     * @param name a name of its own for the test
     * @return the data source
     */
    private static JdbcDataSource h2(String name) {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:" + name + ";DB_CLOSE_DELAY=-1");
        return dataSource;
    }

    /**
     * Every connection handed out, to the driver's own code or to jOOQ, goes through the driver's preparation, and what one
     * connection writes the next one reads
     *
     * @throws Exception if the database fails
     */
    @Test
    void preparesEveryConnection() throws Exception {
        TestStore store = new TestStore(h2("prepare"), 5, 5, SQLDialect.H2);
        try {
            try (Connection connection = store.getConnection(); Statement statement = connection.createStatement()) {
                statement.execute("CREATE TABLE t (v INT)");
                statement.execute("INSERT INTO t VALUES (1)");
            }

            assertEquals(1, store.prepared.get());
            assertEquals(1, store.dslContext().fetchCount(DSL.table(DSL.name("T"))));
            assertEquals(2, store.prepared.get());
            assertTrue(store.testConnection());
        } finally {
            store.dispose();
        }
    }

    /**
     * Connections are returned for use again: many more borrows than the pool holds all succeed
     *
     * @throws Exception if the database fails
     */
    @Test
    void reusesConnections() throws Exception {
        TestStore store = new TestStore(h2("reuse"), 2, 5, SQLDialect.H2);
        try {
            for (int i = 0; i < 50; i++) {
                try (Connection connection = store.getConnection()) {
                    assertTrue(connection.isValid(5));
                }
            }
        } finally {
            store.dispose();
        }
    }

    /**
     * With every connection in use, a borrow waits for the timeout and then fails with a timeout, not forever
     *
     * @throws Exception if the database fails
     */
    @Test
    void timesOutWhenEveryConnectionIsInUse() throws Exception {
        TestStore store = new TestStore(h2("timeout"), 1, 1, SQLDialect.H2);
        try (Connection held = store.getConnection()) {
            long start = System.nanoTime();
            Exception ex = assertThrows(Exception.class, store::getConnection);
            long waited = (System.nanoTime() - start) / 1_000_000L;

            assertTrue(ex instanceof SQLTransientConnectionException || ex.getClass().getSimpleName().equals("TimeoutException"),
                    ex.toString());
            assertTrue(waited >= 500 && waited < 10_000, "waited " + waited + " ms");
        } finally {
            store.dispose();
        }
    }

    /**
     * Disposing twice is harmless, and once disposed no connection is handed out
     *
     * @throws Exception if the database fails
     */
    @Test
    void disposeEndsThePool() throws Exception {
        TestStore store = new TestStore(h2("dispose"), 5, 5, SQLDialect.H2);
        try (Connection connection = store.getConnection()) {
            assertTrue(connection.isValid(5));
        }

        store.dispose();
        store.dispose();

        assertThrows(Exception.class, () -> {
            try (Connection connection = store.getConnection()) {
                connection.isValid(5);
            }
        });
    }

    /**
     * A data source that is only a {@link ConnectionPoolDataSource}, as a custom driver may give, still gets a working pool
     *
     * @throws Exception if the database fails
     */
    @Test
    void poolsADataSourceThatIsOnlyForPooling() throws Exception {
        JdbcDataSource h2 = h2("pooling");
        ConnectionPoolDataSource poolingOnly = new ConnectionPoolDataSource() {
            @Override
            public PooledConnection getPooledConnection() throws SQLException {
                return h2.getPooledConnection();
            }

            @Override
            public PooledConnection getPooledConnection(String user, String password) throws SQLException {
                return h2.getPooledConnection(user, password);
            }

            @Override
            public PrintWriter getLogWriter() throws SQLException {
                return h2.getLogWriter();
            }

            @Override
            public void setLogWriter(PrintWriter out) throws SQLException {
                h2.setLogWriter(out);
            }

            @Override
            public void setLoginTimeout(int seconds) throws SQLException {
                h2.setLoginTimeout(seconds);
            }

            @Override
            public int getLoginTimeout() throws SQLException {
                return h2.getLoginTimeout();
            }

            @Override
            public java.util.logging.Logger getParentLogger() throws SQLFeatureNotSupportedException {
                return h2.getParentLogger();
            }
        };
        TestStore store = new TestStore(poolingOnly, 2, 5, SQLDialect.H2);
        try {
            for (int i = 0; i < 10; i++) {
                try (Connection connection = store.getConnection()) {
                    assertTrue(connection.isValid(5));
                }
            }
            assertEquals(10, store.prepared.get());
            assertTrue(store.testConnection());
        } finally {
            store.dispose();
        }
    }

    /**
     * A SQLite file in write-ahead mode takes writes from one connection while another is open
     *
     * @param folder a folder for the database file
     * @throws Exception if the database fails
     */
    @Test
    void sqliteTakesWritesWhileAnotherConnectionIsOpen(@TempDir Path folder) throws Exception {
        SQLiteConfig config = new SQLiteConfig();
        config.setJournalMode(SQLiteConfig.JournalMode.WAL);
        config.setBusyTimeout(10000);
        SQLiteConnectionPoolDataSource dataSource = new SQLiteConnectionPoolDataSource(config);
        dataSource.setUrl("jdbc:sqlite:" + folder.resolve("pool.db"));
        TestStore store = new TestStore(dataSource, 5, 5, SQLDialect.SQLITE);
        try (Connection reader = store.getConnection()) {
            try (Connection writer = store.getConnection(); Statement statement = writer.createStatement()) {
                statement.execute("CREATE TABLE t (v INTEGER)");
                statement.execute("INSERT INTO t VALUES (1)");
            }

            assertEquals(1, store.dslContext().fetchCount(DSL.table(DSL.name("t"))));
            assertTrue(reader.isValid(5));
        } finally {
            store.dispose();
        }
    }
}
