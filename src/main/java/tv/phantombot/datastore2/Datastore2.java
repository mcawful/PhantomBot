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

import java.io.FileNotFoundException;
import java.lang.reflect.InvocationTargetException;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;

import javax.sql.ConnectionPoolDataSource;
import javax.sql.DataSource;

import org.jooq.DSLContext;
import org.jooq.DataType;
import org.jooq.ExecutorProvider;
import org.jooq.Meta;
import org.jooq.RecordListener;
import org.jooq.SQLDialect;
import org.jooq.Table;
import org.jooq.conf.SettingsTools;
import org.jooq.impl.DSL;
import org.jooq.impl.DataSourceConnectionProvider;
import org.jooq.impl.DefaultConfiguration;
import org.springframework.boot.jooq.autoconfigure.DefaultConfigurationCustomizer;
import org.springframework.boot.jooq.autoconfigure.ExceptionTranslatorExecuteListener;
import org.springframework.boot.jooq.autoconfigure.SpringTransactionProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.jdbc.datasource.TransactionAwareDataSourceProxy;
import org.springframework.transaction.PlatformTransactionManager;

import tv.phantombot.config.CaselessProperties;
import tv.phantombot.datastore.DataStore;
import tv.phantombot.datastore.DatastoreBootstrap;
import tv.phantombot.datastore.DatastoreSettings;
import tv.phantombot.datastore.SchemaInitializer;
import tv.phantombot.datastore2.record.AttachableRecord;
import tv.phantombot.scheduling.ExecutorService;
import tv.phantombot.util.Reflect;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import biz.source_code.miniConnectionPoolManager.MiniConnectionPoolManager;
import biz.source_code.miniConnectionPoolManager.MiniConnectionPoolManager.TimeoutException;
import reactor.core.publisher.Mono;
import tv.phantombot.util.TimeZones;

/**
 * Manages a JDBC-compatible, SQL-based, data storage method
 * <p>
 * The bot loads the datastore driver named by the property {@code datastore} in botlogin.txt. If it is not set or is blank,
 * {@link H2Store2} is used
 * <p>
 * Builtin datastore drivers are not case-sensitive. Custom datastore drivers are case-sensitive
 * <p>
 * If loading a custom datastore driver, the following requirements must be met:
 * <ul>
 * <li>Must extend {@link Datastore2}</li>
 * <li>Must call {@link #init(ConnectionPoolDataSource, SQLDialect)} or {@link #init(ConnectionPoolDataSource, int, int, SQLDialect)}, passing in a valid {@link ConnectionPoolDataSource}, in the constructor.
 * If it is also a {@link DataSource}, as the data sources of JDBC drivers are, HikariCP pools its connections. Once the driver is
 * created, the bot replaces the {@link DSLContext} made by {@code init} with the one Spring Boot makes from the same data source and
 * dialect</li>
 * <li>May optionally start a timer in the constructor to periodically call {@link #doMaintenance()}</li>
 * <li>Must be in a JAR file located in the {@code ./datastores} folder</li>
 * <li>The name of the JAR file must match the output of {@link Class#getSimpleName()} (Classname) of the type, including case</li>
 * <li>The {@code .jar} file extension on the JAR file must be lower-case</li>
 * <li>The value of the {@code datastore} property in botlogin.txt must match the output of {@link Class#getName()} (Fully qualified classname) of the type, including case</li>
 * </ul>
 *
 * @see <a href="https://docs.oracle.com/javase/tutorial/jdbc/basics/index.html" target="_blank">JDBC Basics</a>
 *
 * @author gmt2001
 */
public abstract class Datastore2 {
    /**
     * Paths to exclude when calling {@link Reflect#loadPackageRecursive(String, List)}
     */
    private static final List<String> REFLECT_EXCLUDE = List.of("/meta/", "/records/");
    /**
     * Table name prefix for all tables created as POJOs
     */
    public static final String PREFIX = "phantombot2_";
    /**
     * The pool of {@link Connection} objects, for a data source that is a {@link DataSource}
     */
    private HikariDataSource pool;
    /**
     * The older pool, only for a custom driver whose data source is not a {@link DataSource}
     */
    @SuppressWarnings("deprecation")
    private MiniConnectionPoolManager connectionPoolManager;
    /**
     * The {@link DataSource} view of the pool, on which the Spring transactions run
     */
    private Datastore2DataSource dataSource;
    /**
     * The Spring transaction manager of the datastore
     */
    private DataSourceTransactionManager transactionManager;
    /**
     * The dialect of the driver
     */
    private SQLDialect sqlDialect;
    /**
     * Instance of {@link DSLContext} for generating and executing SQL statements
     */
    private DSLContext dslContext;
    /**
     * Mono that caches the table list
     */
    private Mono<List<Table<?>>> tableMono = null;
    /**
     * Internal dispose sync
     */
    private boolean isDisposed = false;

    /**
     * The datastore the bot loaded
     */
    private static volatile Datastore2 current;

    /**
     * Tells whether the stream is live; not live until {@link #setStreamOnlineCheck(BooleanSupplier)} is called
     */
    private volatile BooleanSupplier streamOnlineCheck = () -> false;

    /**
     * Returns the datastore the bot loaded
     * <p>
     * For the records and tables, which jOOQ creates itself, and the {@link DataStore} that scripts use; everything else
     * injects {@link Datastore2}
     *
     * @return the datastore; {@code null} before it is loaded
     */
    public static Datastore2 current() {
        return current;
    }

    /**
     * Sets how the datastore tells whether the stream is live
     *
     * @param streamOnlineCheck returns {@code true} while the stream is live
     */
    public void setStreamOnlineCheck(BooleanSupplier streamOnlineCheck) {
        this.streamOnlineCheck = streamOnlineCheck;
    }

    /**
     * Returns whether the stream is live, so a driver can put off heavy maintenance until it is not
     *
     * @return {@code true} if the stream is live; {@code false} until the bot knows
     */
    protected final boolean isStreamOnline() {
        return this.streamOnlineCheck.getAsBoolean();
    }

    /**
     * Returns a timestamp suitable for database backup names in the format {@code yyyy-MM-dd.hh-mm-ss}
     *
     * @return the timestamp
     */
    public static String timestamp() {
        return LocalDateTime.now(TimeZones.zoneId()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd.hh-mm-ss"));
    }

    /**
     * Creates the {@link Datastore2} bean, and the {@link DataStore}, {@link DataSource} and transaction manager beans which use it
     * <p>
     * Spring Boot makes the {@link DSLContext} bean from the data source and transaction manager of the loaded driver, set up by
     * {@link #datastoreJooqSettings(LoadedDatastore2)}; the {@link Datastore2} bean is the driver with that {@link DSLContext} and the
     * tables of the bot
     */
    @org.springframework.context.annotation.Configuration(proxyBeanMethods = false)
    static class Datastore2Factory {

        /**
         * A loaded driver, which does not have the {@link DSLContext} bean or the tables of the bot yet
         *
         * @param datastore2 the driver
         */
        record LoadedDatastore2(Datastore2 datastore2) {
        }

        /**
         * Provides the {@link DataStore}, the key-value view of the datastore that scripts reach as {@code $.inidb}
         * <p>
         * It holds no connection of its own, but it reads the datastore when it is used, so it is created after the datastore
         *
         * @param datastore2 the datastore
         * @return the {@link DataStore}
         */
        @Bean(destroyMethod = "")
        DataStore dataStore(Datastore2 datastore2) {
            return DataStore.instance();
        }

        /**
         * Initializes the datastore selected by the {@code datastore} property in botlogin.txt, as described in {@link Datastore2}
         * <p>
         * A bot with no {@code datastore} set and an old SQLite database with tables in it is switched to {@code SQLiteStore2}
         * first. The bot disposes of the datastore itself when it shuts down, so Spring does not
         *
         * @param caselessProperties the {@link CaselessProperties}
         * @param datastoreSettings the {@link DatastoreSettings}
         * @param reflect finds the built-in drivers
         * @return the loaded driver
         * @throws IllegalStateException if the datastore could not be loaded, which stops the bot from starting
         */
        @Bean
        LoadedDatastore2 loadedDatastore2(CaselessProperties caselessProperties, DatastoreSettings datastoreSettings, Reflect reflect) {
            tv.phantombot.console.debug.println("Init Datastore2");
            DatastoreBootstrap.switchOldSqliteBot(caselessProperties, datastoreSettings);
            String dataStoreType = datastoreSettings.datastore();
            Datastore2 datastore2 = Datastore2.init(dataStoreType, reflect);

            if (datastore2 == null || datastore2.dslContext() == null) {
                throw new IllegalStateException("The datastore " + dataStoreType + " could not be loaded, so the bot can not start");
            }

            return new LoadedDatastore2(datastore2);
        }

        /**
         * Provides the datastore, which uses the {@link DSLContext} bean from here on, and creates the tables of the bot that are
         * missing
         *
         * @param loaded the loaded driver
         * @param dslContext the {@link DSLContext} Spring Boot made for it
         * @return the datastore
         */
        @Bean(destroyMethod = "")
        Datastore2 datastore2(LoadedDatastore2 loaded, DSLContext dslContext) {
            Datastore2 datastore2 = loaded.datastore2();
            datastore2.dslContext = dslContext;
            Datastore2.current = datastore2;
            // The tables are made here, before any bean can reach them; the DataStore bean depends on this one
            SchemaInitializer.createTables(datastore2, DataStore.instance());
            return datastore2;
        }

        /**
         * Sets the dialect of the loaded driver and the bot's jOOQ settings on the configuration of the {@link DSLContext} bean
         * <p>
         * Spring Boot also guesses a dialect from the database, which this replaces, since a driver may choose another
         *
         * @param loaded the loaded driver
         * @return the customizer
         */
        @Bean
        DefaultConfigurationCustomizer datastoreJooqSettings(LoadedDatastore2 loaded) {
            return loaded.datastore2()::customize;
        }

        /**
         * Keeps the exceptions of jOOQ, which {@link DataStore}, the drivers and the scripts catch, instead of turning them into
         * those of Spring, as Spring Boot would
         *
         * @return a listener which does nothing
         */
        @Bean
        ExceptionTranslatorExecuteListener jooqExceptions() {
            return new ExceptionTranslatorExecuteListener() {
            };
        }

        /**
         * Provides a {@link DataSource} which hands out the connections of the datastore
         *
         * @param loaded the loaded driver
         * @return the {@link DataSource}
         */
        @Bean(destroyMethod = "")
        DataSource dataSource(LoadedDatastore2 loaded) {
            return loaded.datastore2().dataSource();
        }

        /**
         * Provides the transaction manager of the datastore, on which the jOOQ transactions run too
         *
         * @param loaded the loaded driver
         * @return the transaction manager
         */
        @Bean
        PlatformTransactionManager transactionManager(LoadedDatastore2 loaded) {
            return loaded.datastore2().transactionManager();
        }
    }

    /**
     * Initializes a new instance of Datastore2
     *
     * @param dataStoreType the implementation of Datastore2 to initialize
     * @param reflect finds the built-in drivers
     * @return an instance of Datastore2; {@code null} on failure
     */
    static synchronized Datastore2 init(String dataStoreType, Reflect reflect) {
        String packageName;
        String className;

        if (dataStoreType.isBlank()) {
            dataStoreType = "H2Store2";
        }

        // A built-in store named with its old package, com.gmt2001.datastore2.<Name>
        dataStoreType = dataStoreType.replaceFirst("^com\\.gmt2001\\.datastore2\\.", "");

        // Split into package name and class name
        // Use default package name if missing
        if (!dataStoreType.contains(".")) {
            tv.phantombot.console.debug.println("Using default package name");
            packageName = "tv.phantombot.datastore2.";
            className = dataStoreType;
            dataStoreType = packageName + className;
        } else {
            packageName = dataStoreType.substring(0, dataStoreType.lastIndexOf(".") + 1);
            className = dataStoreType.substring(dataStoreType.lastIndexOf(".") + 1);
        }

        Class<?> t;
        ClassLoader loader = null;

        if (packageName.startsWith("tv.phantombot.datastore2.")) {
            tv.phantombot.console.debug.println("Checking for a built-in driver");
            // Resolve builtin classes case-insensitively
            final String fDataStoreType = className;
            final String fDataStoreType2 = DataStore.resolveClassname(className);
            Optional<String> tempdataStoreType = reflect
                .loadPackageRecursive(Datastore2.class.getName()
                    .substring(0, Datastore2.class.getName().lastIndexOf('.')), REFLECT_EXCLUDE)
                .getSubTypesOf(Datastore2.class).stream().filter((c) -> {
                    return c.getSimpleName().equalsIgnoreCase(fDataStoreType)
                        || c.getSimpleName().equalsIgnoreCase(fDataStoreType2);
                }).map(c -> c.getName()).findFirst();

            if (tempdataStoreType.isPresent()) {
                tv.phantombot.console.debug.println("Found a built-in driver");
                dataStoreType = tempdataStoreType.get();
                loader = Datastore2.class.getClassLoader();
            }
        }

        if (loader == null) {
            tv.phantombot.console.debug.println("Preparing to load a custom driver");
            // Set loader to retrieve custom classes from jar files
            try {
                loader = new URLClassLoader(new URL[] { customDriverJar(className) },
                        Datastore2.class.getClassLoader());
            } catch (MalformedURLException ex) {
                tv.phantombot.console.debug.println("Failed to prepare a URLClassLoader");
                tv.phantombot.console.err.logStackTrace(ex);
                loader = Datastore2.class.getClassLoader();
            }
        }

        tv.phantombot.console.debug.println("Attempting to load Datastore2 driver " + dataStoreType);

        try {
            // Attempt to load into memory
            t = Class.forName(dataStoreType, true, loader);
            // Attempt to instantiate
            Datastore2 instance = (Datastore2)t.getDeclaredConstructor().newInstance();
            tv.phantombot.console.debug.println("Datastore2 driver initialized");
            return instance;
        } catch (NoSuchMethodException | SecurityException | InstantiationException | IllegalAccessException | IllegalArgumentException
                | InvocationTargetException | ClassNotFoundException ex) {
                tv.phantombot.console.err.println("Unable to load the Datastore2 driver " + dataStoreType);
                tv.phantombot.console.err.printStackTrace(ex, Map.of("dataStoreType", dataStoreType));
                if (ex.getCause() != null) {
                    tv.phantombot.console.err.println("Caused by: " + ex.getCause().getClass().getName() + ": " + ex.getCause().getMessage());
                }
        }

        return null;
    }

    /**
     * Returns the location of the jar holding a custom Datastore2 driver: {@code datastores/<className>.jar} in the bot folder
     *
     * @param className the class name of the driver
     * @return the URL of the jar
     * @throws MalformedURLException if the path can not be turned into a URL
     */
    static URL customDriverJar(String className) throws MalformedURLException {
        return Paths.get(Reflect.GetExecutionPath(), "datastores", className + ".jar").toUri().toURL();
    }

    /**
     * Instance Initializer. Sets a max connections of 30 and a timeout of 20
     * <p>
     * Valid dialects:
     * <ul>
     * <li>{@link SQLDialect#DERBY}</li>
     * <li>{@link SQLDialect#FIREBIRD}</li>
     * <li>{@link SQLDialect#H2}</li>
     * <li>{@link SQLDialect#HSQLDB}</li>
     * <li>{@link SQLDialect#MARIADB}</li>
     * <li>{@link SQLDialect#MYSQL}</li>
     * <li>{@link SQLDialect#POSTGRES}</li>
     * <li>{@link SQLDialect#SQLITE}</li>
     * <li>{@link SQLDialect#YUGABYTEDB}</li>
     * </ul>
     * <p>
     * <i>NOTE: SQL will be generated according to the latest supported version of the selected database dialect</i>
     *
     * @param dataSource the data source; pooled by HikariCP if it is also a {@link DataSource}
     * @param sqlDialect the dialect to use with objects created from the {@link DSLContext}
     */
    protected void init(ConnectionPoolDataSource dataSource, SQLDialect sqlDialect) {
        this.init(dataSource, 30, 20, sqlDialect);
    }

    /**
     * Instance Initializer
     * <p>
     * Valid dialects:
     * <ul>
     * <li>{@link SQLDialect#DERBY}</li>
     * <li>{@link SQLDialect#FIREBIRD}</li>
     * <li>{@link SQLDialect#H2}</li>
     * <li>{@link SQLDialect#HSQLDB}</li>
     * <li>{@link SQLDialect#MARIADB}</li>
     * <li>{@link SQLDialect#MYSQL}</li>
     * <li>{@link SQLDialect#POSTGRES}</li>
     * <li>{@link SQLDialect#SQLITE}</li>
     * <li>{@link SQLDialect#YUGABYTEDB}</li>
     * </ul>
     * <p>
     * <i>NOTE: SQL will be generated according to the latest supported version of the selected database dialect</i>
     *
     * @param dataSource the data source; pooled by HikariCP if it is also a {@link DataSource}, as the data sources of JDBC drivers
     *                   are, and otherwise by the older {@link MiniConnectionPoolManager}
     * @param maxConnections the maximum number of {@link Connection} objects to hold in the pool
     * @param timeout the number of seconds until a call to {@link #getConnection()} fails waiting for a {@link Connection} to become available
     * @param sqlDialect the dialect to use with objects created from the {@link DSLContext}
     */
    @SuppressWarnings("deprecation")
    protected void init(ConnectionPoolDataSource dataSource, int maxConnections, int timeout, SQLDialect sqlDialect) {
        if (dataSource instanceof DataSource source) {
            HikariConfig config = new HikariConfig();
            config.setPoolName("Datastore2-" + this.getClass().getSimpleName());
            config.setDataSource(source);
            config.setMaximumPoolSize(maxConnections);
            // A few connections are kept open; more are opened under load and closed again after 10 minutes unused
            config.setMinimumIdle(Math.min(2, maxConnections));
            config.setConnectionTimeout(timeout * 1000L);
            // As with the older pool, a database that can not be reached yet fails the first use, not the start of the pool
            config.setInitializationFailTimeout(-1L);
            this.pool = new HikariDataSource(config);
        } else {
            this.connectionPoolManager = new MiniConnectionPoolManager(dataSource, maxConnections, timeout);
        }

        this.dataSource = new Datastore2DataSource(this);
        this.transactionManager = new DataSourceTransactionManager(this.dataSource);

        this.sqlDialect = sqlDialect;

        // The same parts as in the configuration Spring Boot makes for the DSLContext bean of the loaded datastore, which then
        // takes the place of this one. Inside a Spring transaction the statements use its connection, so they are part of it
        DefaultConfiguration configuration = new DefaultConfiguration();
        configuration.set(new DataSourceConnectionProvider(new TransactionAwareDataSourceProxy(this.dataSource)));
        configuration.set(new SpringTransactionProvider(this.transactionManager));
        this.customize(configuration);
        this.dslContext = DSL.using(configuration);
    }

    /**
     * Sets the dialect of the driver and the bot's jOOQ settings on a configuration
     * <p>
     * Used on the configuration the driver makes for itself, and on the one Spring Boot makes for the {@link DSLContext} bean
     *
     * @param configuration the configuration
     */
    private void customize(DefaultConfiguration configuration) {
        configuration.set(this.sqlDialect).set(new ExecutorProvider(){
            @Override
            public Executor provide() {
                return ExecutorService.executorService();
            }

        }).set(RecordListener.onLoadEnd(ctx -> {
            if (AttachableRecord.class.isAssignableFrom(ctx.record().getClass())) {
                ((AttachableRecord) ctx.record()).doAttachments();
            }
        })).set(SettingsTools.defaultSettings().withReturnIdentityOnUpdatableRecord(false));
    }

    /**
     * Checks if JOOQ supports the software version of the connected database
     * 
     * @param dialect the {@link SQLDialect} to check againse
     * @param connection a valid {@link Connection} to the database
     * @param className the name of the Datastore2 subclass that is requesting the check
     * @throws IllegalStateException if the detected software version of the database is not supported by JOOQ
     * @throws SQLException if a database access error occurs
     */
    protected void checkVersion(SQLDialect dialect, Connection connection, String className) throws IllegalStateException, SQLException {
        DatabaseMetaData metadata = connection.getMetaData();
        int major = metadata.getDatabaseMajorVersion();
        int minor = metadata.getDatabaseMinorVersion();
        String product = metadata.getDatabaseProductVersion();
        if (!dialect.supportsDatabaseVersion(major, minor, product)) {
            throw new IllegalStateException("Detected " + dialect.getName() + " (" + major + "." + minor + "." + product + "), but " + className + " requires a newer version");
        }
    }

    /**
     * Allows the driver to perform operations to prepare the connection for use, such as selecting the schema
     *
     * @param connection the connection to prepare
     * @throws SQLException if a database access error occurs
     */
    protected void prepareConnection(Connection connection) throws SQLException {
    }

    /**
     * Allows the driver to perform operations to prepare a meta object for use, such as selecting the schema
     * 
     * @return A {@link Meta} object for the current database
     */
    public Meta meta() {
        return this.dslContext().meta();
    }

    /**
     * Returns a {@link Meta} object with only the tables of the connection's own database, for a driver whose user may also see
     * other databases, such as that of another bot on the same server
     * <p>
     * The name is the one the server gives for the connection's database, which matches the letter case it keeps
     *
     * @return a {@link Meta} object for the connection's own database
     */
    protected final Meta currentSchemaMeta() {
        String database = this.dslContext().fetchValue(DSL.currentSchema());
        return this.dslContext().meta().filterSchemas(schema -> schema.getName().equals(database));
    }

    /**
     * Retrieves a {@link Connection} from the connection pool
     *
     * <p>
     * If the maximum number of connections are already in use, the method waits until a connection becomes available or the timeout
     * has elapsed
     * <p>
     * When the application is finished using the connection, it must call {@link Connection#close()} on it in order
     * to return it to the connection pool
     * <p>
     * Consider using try-with-resources instead to safely auto-close the connection
     * <p>
     * Transactions are <b>not</b> committed automatically when closing a {@link Connection} that has auto-commit disabled
     *
     * @return a new {@link Connection} object
     * @throws SQLException if a database access error occurs, or, with the HikariCP pool, no connection becomes available within
     *             the timeout ({@link java.sql.SQLTransientConnectionException})
     * @throws TimeoutException when no connection becomes available within the timeout, with the older pool only
     */
    @SuppressWarnings("deprecation")
    public Connection getConnection() throws SQLException, TimeoutException {
        Connection connection = this.pool != null ? this.pool.getConnection() : this.connectionPoolManager.getConnection();
        this.prepareConnection(connection);
        return connection;
    }

    /**
     * Tests if the database is accessible
     * <p>
     * How this is achieved is driver-defined, but is usually something similar to executing {@code SELECT 1;}
     *
     * @return {@code true} if a valid connection can be established to the database before the timeout expires
     * @throws SQLException if a database access error occurs
     */
    @SuppressWarnings("deprecation")
    public boolean testConnection() throws SQLException {
        if (this.pool != null) {
            // HikariCP checks a connection before it hands it out
            try (Connection con = this.pool.getConnection()) {
                return true;
            } catch (SQLTransientConnectionException ex) {
                tv.phantombot.console.debug.printStackTrace(ex);
            }

            return false;
        }

        try (Connection con = this.connectionPoolManager.getValidConnection()) {
            return true;
        } catch (TimeoutException ex) {
            tv.phantombot.console.debug.printStackTrace(ex);
        }

        return false;
    }

    /**
     * Returns the {@link DataSource} view of the pool
     * <p>
     * Unlike {@link #getConnection()}, a connection taken with {@link DataSourceUtils#getConnection(DataSource)} from it is that
     * of the running Spring transaction, if there is one
     *
     * @return the data source
     */
    public DataSource dataSource() {
        return this.dataSource;
    }

    /**
     * Returns the Spring transaction manager of the datastore
     * <p>
     * The statements of {@link #dslContext()}, and the records of the bot, take part in its transactions
     *
     * @return the transaction manager
     */
    public PlatformTransactionManager transactionManager() {
        return this.transactionManager;
    }

    /**
     * Returns the {@link DSLContext} which can be used to start a fluent statement
     *
     * @see <a href="https://www.jooq.org/doc/3.21/manual/sql-building/" target="_blank">JOOQ - SQL Building</a>
     *
     * @return the {@link DSLContext}
     */
    public DSLContext dslContext() {
        return this.dslContext;
    }

    /**
     * Instantiates {@link #tableMono} with the latest list of available tables in the database
     */
    private void tableMono() {
        this.tableMono = Mono.<List<Table<?>>>create(emitter -> emitter.success(this.meta().getTables())).cache();
    }

    /**
     * Invalidates the cache of known tables
     * <p>
     * This should be called every time a table is created, renamed, or deleted
     */
    public void invalidateTableCache() {
        if (this.tableMono != null) {
            synchronized(this) {
                this.tableMono = null;
            }
        }
    }

    /**
     * Returns a list of cached known tables in a {@link Mono}
     * <p>
     * If the cache has not been invalidated, returns a {@link Mono} which returns the previous cached result
     * <p>
     * If the cache has been invalidated with {@link #invalidateTableCache()}, refreshes the cache
     *
     * @return a {@link Mono} which will provive a list of {@link Table}
     */
    public Mono<List<Table<?>>> tablesAsync() {
        synchronized(this) {
            if (this.tableMono == null) {
                this.tableMono();
            }
        }

        return this.tableMono;
    }

    /**
     * Returns a list of cached known tables, blocking until available
     * <p>
     * If the cache has not been invalidated, returns the previous cached result
     * <p>
     * If the cache has been invalidated with {@link #invalidateTableCache()}, refreshes the cache
     *
     * @return a list of {@link Table}
     */
    public List<Table<?>> tables() {
        return this.tablesAsync().block();
    }

    /**
     * Attempts to find the named table
     *
     * @param tableName the table name
     * @return an {@link Optional} which contains the matching {@link Table}, if found
     */
    public Optional<Table<?>> findTable(String tableName) {
        return this.tables().stream().filter(t -> t.getName().equals(tableName)).findFirst();
    }

    /**
     * Attempts to find the named table
     *
     * @param tableName the table name
     * @return the matching {@link Table}
     * @throws TableDoesNotExistException if the table can not be found or the cache is stale
     */
    public Table<?> findTableRequired(String tableName) throws TableDoesNotExistException {
        Optional<Table<?>> table = this.findTable(tableName);

        if (!table.isPresent()) {
            throw new TableDoesNotExistException(tableName);
        }

        return table.get();
    }

    /**
     * Returns the {@link DataType} representing the {@code LONGTEXT} equivalent SQL data type for the driver
     *
     * @return the DataType
     */
    public abstract DataType<String> longTextDataType();

    /**
     * Indicates if this driver supports making backups without an external tool
     *
     * @return {@code true} if supported
     */
    public boolean supportsBackup() {
        return false;
    }

    /**
     * Indicates if this driver prefers automatic backups to be enabled by default
     *
     * @return {@code true} if enabled by default
     */
    public boolean defaultBackupPreference() {
        return false;
    }

    /**
     * Returns the default backup filename, which is usually the database name with {@link #timestamp()} appended
     *
     * @return the filename
     */
    public String backupFileName() {
        return timestamp();
    }

    /**
     * Performs a backup of the database to the {@code dbbackup} folder
     * <p>
     * The default backup filename is used from {@link #backupFileName()}
     */
    public void backup() {
        this.backup(this.backupFileName());
    }

    /**
     * Performs a backup of the database to the {@code dbbackup} folder
     *
     * @param fileName the name of the backup file
     */
    public void backup(String fileName) {
    }

    /**
     * Restores a database from the specified backup file, which must be in the {@code dbbackup} folder
     *
     * @param fileName the name of the backup file
     * @throws FileNotFoundException if the backup file can not be found
     */
    public void restoreBackup(String fileName) throws FileNotFoundException {
    }

    /**
     * Performs periodic database maintenance
     */
    public void doMaintenance() {
    }

    /**
     * Disposes of resources as necessary
     * <p>
     * Once this is called, the connection pool is invalid and the program must be restarted to futher access the database
     */
    public synchronized void dispose() {
        if (this.isDisposed) {
            return;
        }

        this.isDisposed = true;

        this.driverDispose();

        if (this.pool != null) {
            this.pool.close();
        }

        if (this.connectionPoolManager != null) {
            try {
                this.connectionPoolManager.dispose();
            } catch (SQLException ex) {
                tv.phantombot.console.err.printStackTrace(ex);
            }
        }
    }

    /**
     * Allows the driver to perform additional disposal actions beyond what the base Datastore2 class performs
     * <p>
     * This method is called before the connection pool is disposed
     */
    protected void driverDispose() {
    }
}
