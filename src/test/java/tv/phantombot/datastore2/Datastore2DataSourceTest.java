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

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.SQLTransientConnectionException;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;

import biz.source_code.miniConnectionPoolManager.MiniConnectionPoolManager.TimeoutException;

/**
 * Checks that {@link Datastore2DataSource} hands out the datastore's own connections
 *
 * @author mcawful
 */
class Datastore2DataSourceTest {

    /**
     * A connection comes from the datastore, and a pool timeout becomes a transient connection error
     *
     * @throws Exception if the data source fails unexpectedly
     */
    @Test
    void handsOutTheDatastoreConnections() throws Exception {
        Datastore2 datastore2 = mock(Datastore2.class);
        Connection connection = mock(Connection.class);
        when(datastore2.getConnection()).thenReturn(connection).thenThrow(new TimeoutException());
        DataSource dataSource = new Datastore2DataSource(datastore2);

        assertSame(connection, dataSource.getConnection());
        assertThrows(SQLTransientConnectionException.class, dataSource::getConnection);
        assertThrows(SQLFeatureNotSupportedException.class, () -> dataSource.getConnection("user", "password"));
        assertTrue(dataSource.isWrapperFor(Datastore2.class));
        assertSame(datastore2, dataSource.unwrap(Datastore2.class));
    }
}
