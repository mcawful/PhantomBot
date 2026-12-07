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

import java.io.PrintWriter;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.SQLTransientConnectionException;
import java.util.logging.Logger;

import javax.sql.DataSource;

import biz.source_code.miniConnectionPoolManager.MiniConnectionPoolManager.TimeoutException;

/**
 * A {@link DataSource} that hands out the connections of a {@link Datastore2}
 * <p>
 * Each connection comes from {@link Datastore2#getConnection()}, so it is prepared by the driver as the datastore's own
 * connections are
 *
 * @author mcawful
 */
final class Datastore2DataSource implements DataSource {

    private final Datastore2 datastore2;

    /**
     * Constructor
     *
     * @param datastore2 the datastore
     */
    Datastore2DataSource(Datastore2 datastore2) {
        this.datastore2 = datastore2;
    }

    /**
     * Returns a connection from the datastore's pool
     *
     * @return the connection
     * @throws SQLException if a database access error occurs, or no connection becomes available in time
     */
    @Override
    public Connection getConnection() throws SQLException {
        try {
            return this.datastore2.getConnection();
        } catch (TimeoutException ex) {
            throw new SQLTransientConnectionException(ex.getMessage(), ex);
        }
    }

    /**
     * Not supported: the datastore's pool signs in with the settings in {@code botlogin.txt}
     *
     * @throws SQLFeatureNotSupportedException always
     */
    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        throw new SQLFeatureNotSupportedException("The datastore signs in with the settings in botlogin.txt");
    }

    /**
     * Returns no log writer, since this data source does not log
     *
     * @return {@code null}
     */
    @Override
    public PrintWriter getLogWriter() throws SQLException {
        return null;
    }

    /**
     * Ignored, since this data source does not log
     *
     * @param out the log writer
     */
    @Override
    public void setLogWriter(PrintWriter out) throws SQLException {
    }

    /**
     * Ignored: the datastore's pool has its own timeout
     *
     * @param seconds the timeout
     */
    @Override
    public void setLoginTimeout(int seconds) throws SQLException {
    }

    /**
     * Returns the login timeout, which the datastore's pool sets itself
     *
     * @return {@code 0}, the default
     */
    @Override
    public int getLoginTimeout() throws SQLException {
        return 0;
    }

    /**
     * Not supported
     *
     * @return nothing
     * @throws SQLFeatureNotSupportedException always
     */
    @Override
    public Logger getParentLogger() throws SQLFeatureNotSupportedException {
        throw new SQLFeatureNotSupportedException();
    }

    /**
     * Returns this data source or the datastore, if either is of the given type
     *
     * @param <T> the type
     * @param iface the class of the type
     * @return this data source or the datastore
     * @throws SQLException if neither is of the given type
     */
    @Override
    public <T> T unwrap(Class<T> iface) throws SQLException {
        if (iface.isInstance(this)) {
            return iface.cast(this);
        }

        if (iface.isInstance(this.datastore2)) {
            return iface.cast(this.datastore2);
        }

        throw new SQLException("Not a wrapper for " + iface.getName());
    }

    /**
     * Indicates if this data source or the datastore is of the given type
     *
     * @param iface the class of the type
     * @return {@code true} if either is of the given type
     */
    @Override
    public boolean isWrapperFor(Class<?> iface) throws SQLException {
        return iface.isInstance(this) || iface.isInstance(this.datastore2);
    }
}
