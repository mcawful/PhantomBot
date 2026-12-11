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

/**
 * The database settings from {@code botlogin.txt}
 * <p>
 * Each value is read again at each call; the database reads them when it opens, so a change applies after a restart;
 * {@code backupdbkeepdays} is read at each backup
 *
 * @author mcawful
 */
@Component
public final class DatastoreSettings {

    private final CaselessProperties caselessProperties;

    /**
     * Constructor
     *
     * @param caselessProperties the bot's settings
     */
    public DatastoreSettings(CaselessProperties caselessProperties) {
        this.caselessProperties = caselessProperties;
    }

    /**
     * Returns the type of database
     *
     * @return the name of the {@link tv.phantombot.datastore2.Datastore2} type
     */
    public String datastore() {
        /**
         * @botproperty datastore - The type of DB to use. Valid values: `SQLiteStore2`, `MySQLStore2`, `MariaDBStore2`, `H2Store2`, a custom type as specified in the JavaDoc for Datastore2. `MySQLStore2` needs MySQL 8.4 or newer, `MariaDBStore2` MariaDB 11.8 or newer. Default `H2Store2`
         * @botpropertycatsort datastore 10 30 Datastore
         * @botpropertyrestart datastore
         */
        return this.caselessProperties.getProperty("datastore", "H2Store2");
    }

    /**
     * Returns whether a type of database is set
     *
     * @return {@code true} if {@code datastore} is set
     */
    public boolean hasDatastore() {
        return this.caselessProperties.getProperty("datastore", (String) null) != null;
    }

    /**
     * Returns the name of the H2 database file
     *
     * @return the file name
     */
    public String h2DbFile() {
        /**
         * @botproperty h2dbfile - The name of the H2 database file. Default `phantombot.h2`
         * @botpropertycatsort h2dbfile 20 30 Datastore
         * @botpropertyrestart h2dbfile
         */
        return this.caselessProperties.getProperty("H2DBFile", "phantombot.h2");
    }

    /**
     * Returns the name of the SQLite database file
     *
     * @return the file name
     */
    public String sqliteDbFile() {
        /**
         * @botproperty sqlitedbfile - The name of the SQLite database file. Default `phantombot.db`
         * @botpropertycatsort sqlitedbfile 60 30 Datastore
         * @botpropertyrestart sqlitedbfile
         */
        return this.caselessProperties.getProperty("SQLiteDBFile", "phantombot.db");
    }

    /**
     * Returns the MySQL or MariaDB server
     *
     * @return the address; empty if not set
     */
    public String mysqlHost() {
        /**
         * @botproperty mysqlhost - The IP, domain name, or hostname of the MySQL server
         * @botpropertycatsort mysqlhost 200 30 Datastore
         * @botpropertyrestart mysqlhost
         */
        return this.caselessProperties.getProperty("mysqlhost", "");
    }

    /**
     * Returns the MySQL or MariaDB server's port
     *
     * @return the port; empty for the driver's default
     */
    public String mysqlPort() {
        /**
         * @botproperty mysqlport - The port to use for MySQL connections. Default `3306`
         * @botpropertycatsort mysqlport 210 30 Datastore
         * @botpropertyrestart mysqlport
         */
        return this.caselessProperties.getProperty("mysqlport", "");
    }

    /**
     * Returns the MySQL or MariaDB schema
     *
     * @return the schema; empty if not set
     */
    public String mysqlName() {
        /**
         * @botproperty mysqlname - The schema where the tables for the bot will be created/located on the MySQL server
         * @botpropertycatsort mysqlname 220 30 Datastore
         * @botpropertyrestart mysqlname
         */
        return this.caselessProperties.getProperty("mysqlname", "");
    }

    /**
     * Returns the MySQL or MariaDB user
     *
     * @return the user; empty if not set
     */
    public String mysqlUser() {
        /**
         * @botproperty mysqluser - The username to login as to the MySQL server
         * @botpropertycatsort mysqluser 230 30 Datastore
         * @botpropertyrestart mysqluser
         */
        return this.caselessProperties.getProperty("mysqluser", "");
    }

    /**
     * Returns the MySQL or MariaDB user's password
     *
     * @return the password; empty if not set
     */
    public String mysqlPass() {
        /**
         * @botproperty mysqlpass - The password for `mysqluser`
         * @botpropertycatsort mysqlpass 240 30 Datastore
         * @botpropertyrestart mysqlpass
         */
        return this.caselessProperties.getProperty("mysqlpass", "");
    }

    /**
     * Returns whether the MySQL or MariaDB connection uses SSL
     *
     * @return {@code true} if {@code mysqlssl} is on
     */
    public boolean mysqlSsl() {
        /**
         * @botproperty mysqlssl - Indicates if SSL should be used for the MySQL connection. Default `false`
         * @botpropertycatsort mysqlssl 250 30 Datastore
         * @botpropertyrestart mysqlssl
         */
        return this.caselessProperties.getPropertyAsBoolean("mysqlssl", false);
    }

    /**
     * Returns whether the MySQL driver may ask the server for its public key
     *
     * @return {@code true} if {@code mysqlallowpublickeyretrieval} is on
     */
    public boolean mysqlAllowPublicKeyRetrieval() {
        /**
         * @botproperty mysqlallowpublickeyretrieval - Indicates if retrieval of the public key from the MySQL server is allowed for authentication (needed for newer authentication methods like 'caching_sha2_password'). Default `false`
         * @botpropertycatsort mysqlallowpublickeyretrieval 260 30 Datastore
         * @botpropertyrestart mysqlallowpublickeyretrieval
         */
        return this.caselessProperties.getPropertyAsBoolean("mysqlallowpublickeyretrieval", false);
    }

    /**
     * Returns whether the database is backed up every so often
     *
     * @param driverDefault the database type's own preference, used when neither this setting nor its old name is set
     * @return {@code true} to back it up
     */
    public boolean backupDbAuto(boolean driverDefault) {
        /**
         * @botproperty backupdbauto - If `true`, the database is backed up to the ./backups folder every so often. Default is based on preference of the driver. SQLiteStore2 and H2Store2 default to `true`
         * @botpropertycatsort backupdbauto 400 30 Datastore
         * @botpropertyrestart backupdbauto
         */
        return this.caselessProperties.getPropertyAsBoolean("backupdbauto", this.caselessProperties.getPropertyAsBoolean("backupsqliteauto", driverDefault));
    }

    /**
     * Returns the number of days a database backup is kept
     *
     * @return the days
     */
    public int backupDbKeepDays() {
        /**
         * @botproperty backupdbkeepdays - The number of days before a DB backup is deleted. Default `5`
         * @botpropertycatsort backupdbkeepdays 410 30 Datastore
         */
        return this.caselessProperties.getPropertyAsInt("backupdbkeepdays", this.caselessProperties.getPropertyAsInt("backupsqlitekeepdays", 5));
    }

    /**
     * Returns the number of hours between database backups
     *
     * @return the hours
     */
    public int backupDbHourFrequency() {
        /**
         * @botproperty backupdbhourfrequency - The number of hours between DB backups, if enabled. Default `24`
         * @botpropertycatsort backupdbhourfrequency 420 30 Datastore
         * @botpropertyrestart backupdbhourfrequency
         */
        return this.caselessProperties.getPropertyAsInt("backupdbhourfrequency", this.caselessProperties.getPropertyAsInt("backupsqlitehourfrequency", 24));
    }
}
