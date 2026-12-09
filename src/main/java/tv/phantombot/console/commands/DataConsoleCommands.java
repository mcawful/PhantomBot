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
package tv.phantombot.console.commands;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.IOException;
import java.nio.charset.Charset;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.jooq.CreateIndexIncludeStep;
import org.jooq.CreateIndexStep;
import org.jooq.CreateTableElementListStep;
import org.jooq.DDLQuery;
import org.jooq.DataType;
import org.jooq.Index;
import org.jooq.Table;
import org.jooq.UniqueKey;
import org.jooq.impl.SQLDataType;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import tv.phantombot.datastore.DataStore;
import tv.phantombot.datastore.DatastoreSettings;
import tv.phantombot.datastore2.Datastore2;
import tv.phantombot.datastore2.H2Store2;
import tv.phantombot.datastore2.MariaDBStore2;
import tv.phantombot.datastore2.MySQLStore2;
import tv.phantombot.datastore2.SQLiteStore2;
import tv.phantombot.script.RhinoRuntime;
import tv.phantombot.util.TimeZones;

/**
 * Console commands for the database and the data in it
 *
 * @author mcawful
 */
@Component
final class DataConsoleCommands implements ConsoleCommand {

    /**
     * The commands this bean runs
     */
    static final List<String> NAMES = List.of("checkytquota", "exportpoints", "importpoints", "createcmdlist", "backupdb", "restoredb", "convertdb");

    private final DatastoreSettings datastoreSettings;
    private final ObjectProvider<Datastore2> datastore2Provider;
    private final DataStore dataStore;

    /**
     * Constructor
     *
     * @param datastoreSettings the {@link DatastoreSettings}
     * @param datastore2Provider provides the {@link Datastore2}
     * @param dataStore the {@link DataStore}
     */
    DataConsoleCommands(DatastoreSettings datastoreSettings, ObjectProvider<Datastore2> datastore2Provider, DataStore dataStore) {
        this.datastoreSettings = datastoreSettings;
        this.datastore2Provider = datastore2Provider;
        this.dataStore = dataStore;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<String> names() {
        return NAMES;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void run(String message, String arguments, String[] argument) {
        /**
         * @consolecommand checkytquota - This command checks the quota points used by
         *                 YouTube.
         */
        if (message.equalsIgnoreCase("checkytquota")) {
            String ytQuotaDate = this.dataStore.GetString("youtubePlayer", "", "quotaDate");
            String ytQuotaPoints = this.dataStore.GetString("youtubePlayer", "", "quotaPoints");

            if (ytQuotaDate == null || ytQuotaPoints == null) {
                tv.phantombot.console.out.println("No YouTube Quota Data Found.");
            } else {
                tv.phantombot.console.out
                        .println("YouTube Quota Date (US/Pacific): " + ytQuotaDate + " Points Used: " + ytQuotaPoints);
            }
            return;
        }

        /**
         * @consolecommand exportpoints - This command exports points and time to a CSV
         *                 file.
         */
        if (message.equalsIgnoreCase("exportpoints")) {
            tv.phantombot.console.out.println("[CONSOLE] Executing exportpoints.");

            // Top headers of the CSV file.
            String[] headers = new String[] { "Username", "Seconds", "Points" };
            // All points keys.
            String[] keys = this.dataStore.GetKeyList("points", "");
            // Array to store our values.
            List<String[]> values = new ArrayList<>();

            // Loop that gets all points and time.
            for (String key : keys) {
                String[] str = new String[3];
                str[0] = key;
                str[1] = (this.dataStore.exists("time", key)
                        ? this.dataStore.get("time", key)
                        : "0");
                str[2] = this.dataStore.get("points", key);
                values.add(str);
            }

            // Export to CSV.
            toCSV(headers, values, "points_export.csv");
            tv.phantombot.console.out.println("[CONSOLE] Points have been exported to points_export.csv");
            return;
        }

        /**
         * @consolecommand importpoints - This command imports time and points from a
         *                 csv file in format (Username,Seconds,Points)
         */
        if (message.equalsIgnoreCase("importpoints")) {
            if (argument == null || argument.length < 1) {
                tv.phantombot.console.out.println(
                        "Command usage: import  [filename.csv in ./addons/import with header (Username,Seconds,Points)]");
                return;
            }

            File file = new File("./addons/import/" + argument[0]);
            if (!file.exists()) {
                tv.phantombot.console.out
                        .println("File " + argument[0] + " does not exist in the folder ./addons/import");
                return;
            }

            try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
                StringBuilder builder = new StringBuilder();
                String line = reader.readLine(); // ignore first line because its csv format.

                if (!line.equalsIgnoreCase("Username,Seconds,Points")) {
                    tv.phantombot.console.out.println("File format is incorrect: (Username,Seconds,Points)");
                    return;
                }

                while (line != null) {
                    line = reader.readLine();
                    builder.append(line + System.lineSeparator());
                }

                String[] finalStr = builder.toString().split(System.lineSeparator());

                for (int i = 0; i < finalStr.length; i++) {
                    String[] parts = finalStr[i].split(",");
                    String username = parts[0].toLowerCase();
                    int seconds;
                    int points;

                    try {
                        seconds = Integer.parseInt(parts[1]);
                    } catch (NumberFormatException ex) {
                        tv.phantombot.console.out.println("Failed to parse seconds number: " + parts[1]);
                        continue;
                    }

                    try {
                        points = Integer.parseInt(parts[2]);
                    } catch (NumberFormatException ex) {
                        tv.phantombot.console.out.println("Failed to parse points number: " + parts[2]);
                        continue;
                    }

                    this.dataStore.incr("points", username, points);
                    this.dataStore.incr("time", username, seconds);
                    tv.phantombot.console.out.println(
                            "[IMPORTED] " + username + " -- Points (" + points + ") -- Time (" + seconds + ")");
                }
            } catch (IOException ex) {
                tv.phantombot.console.err.println(ex);
            }
            return;
        }

        /**
         * @consolecommand createcmdlist - Creates a list of all commands with their
         *                 permissions as a CSV.
         */
        if (message.equalsIgnoreCase("createcmdlist")) {
            tv.phantombot.console.out.println("[CONSOLE] Executing createcmdlist.");

            // Headers of the CSV file.
            String[] headers = new String[] { "Command", "Permission", "Module" };
            // All commands.
            String[] keys = this.dataStore.GetKeyList("permcom", "");
            // Array to store commands.
            List<String[]> values = new ArrayList<>();

            for (String key : keys) {
                String[] str = new String[3];
                str[0] = ("!" + key);
                str[1] = this.dataStore.get("groups",
                        this.dataStore.get("permcom", key));
                str[2] = RhinoRuntime.callGlobalExposedScriptMethod("getCommandScript",
                        key.contains(" ") ? key.substring(0, key.indexOf(' ')) : key);
                // If the module is disabled, return.
                if (str[2].contains("Undefined")) {
                    continue;
                }
                values.add(str);
            }

            // Export to CSV
            toCSV(headers, values, "command_list.csv");
            tv.phantombot.console.out.println("[CONSOLE] Command list has been created under command_list.csv");
            return;
        }

        /**
         * @consolecommand backupdb - Creates a backup of the current database.
         */
        if (message.equalsIgnoreCase("backupdb")) {
            if (!this.datastore2Provider.getObject().supportsBackup()) {
                tv.phantombot.console.err
                        .println("[CONSOLE] Current database type does not support backup/restore from PhantomBot");
                return;
            }

            tv.phantombot.console.out.println("[CONSOLE] Executing backupdb");
            String timestamp = LocalDateTime.now(TimeZones.zoneId())
                    .format(DateTimeFormatter.ofPattern("ddMMyyyy.hhmmss"));

            this.datastore2Provider.getObject().backup("phantombot.manual.backup." + timestamp + ".db");
            tv.phantombot.console.out.println(
                    "[CONSOLE] Created database backup at ./dbbackup/phantombot.manual.backup." + timestamp + ".db");
            return;
        }

        /**
         * @consolecommand restoredb (filename) - Restores a backup of the database.
         */
        if (message.equalsIgnoreCase("restoredb")) {
            if (!this.datastore2Provider.getObject().supportsBackup()) {
                tv.phantombot.console.err
                        .println("[CONSOLE] Current database type does not support backup/restore from PhantomBot");
                return;
            }

            if (argument == null || argument.length == 0 || argument[0].isBlank()) {
                tv.phantombot.console.err
                        .println("[CONSOLE] Please provide a filename in the dbbackup folder to restore from");
                return;
            }

            tv.phantombot.console.out.println("[CONSOLE] Executing restoredb");
            try {
                this.datastore2Provider.getObject().restoreBackup(argument[0]);
            } catch (FileNotFoundException e) {
                tv.phantombot.console.err.println("[CONSOLE] Could not find file " + e.getMessage());
            }
            return;
        }

        /**
         * @consolecommand convertdb (old db type) - Converts an existing DB to the
         *                 current DB type. Parameter should be one of: H2, MySQL,
         *                 MariaDB, SQLite
         */
        if (message.equalsIgnoreCase("convertdb")) {
            if (argument == null || argument.length == 0 || argument[0].isBlank()
                    || !List.of("h2", "mysql", "mariadb", "sqlite").contains(argument[0].toLowerCase())) {
                tv.phantombot.console.err.println("[convertdb] Usage: convertdb (oldDBType)");
                tv.phantombot.console.err.println(
                        "[convertdb] Must specify the old DB type to convert from: H2, MySQL, MariaDB, or SQLite");
                return;
            }
            String oldtype = argument[0].trim().toLowerCase();
            String datastoretype = this.datastoreSettings.datastore();
            String datastoretypel = datastoretype.toLowerCase();
            if ((datastoretypel.startsWith("mysql") && oldtype.equals("mariadb"))
                    || (datastoretypel.startsWith("maria") && oldtype.equals("mysql"))) {
                tv.phantombot.console.err.println(
                        "[convertdb] Can not convert directly between MySQL and Maria DB. Please convert to H2 first");
                return;
            }

            if (datastoretypel.startsWith(oldtype)) {
                tv.phantombot.console.err.println("[convertdb] Can not convert " + datastoretype + " to itself");
                return;
            }

            tv.phantombot.console.out.println(
                    "[convertdb] Converting " + oldtype + " to " + datastoretype + ". This may take some time...");

            Datastore2 newdb = this.datastore2Provider.getObject();
            Datastore2 olddb;

            switch (oldtype) {
                case "h2":
                    olddb = new H2Store2();
                    break;
                case "mysql":
                    olddb = new MySQLStore2();
                    break;
                case "mariadb":
                    olddb = new MariaDBStore2();
                    break;
                case "sqlite":
                    olddb = new SQLiteStore2();
                    break;
                default:
                    tv.phantombot.console.err.println("[convertdb] Failed to find a DataStore2 type for " + oldtype);
                    return;
            }

            try {
                if (olddb.supportsBackup()) {
                    try {
                        tv.phantombot.console.out
                                .println("[convertdb] Creating a backup of the " + oldtype + " DB before starting...");
                        olddb.backup();
                    } catch (Exception ex) {
                        tv.phantombot.console.err.printStackTrace(ex);
                    }
                }
                if (newdb.supportsBackup()) {
                    try {
                        tv.phantombot.console.out
                                .println(
                                        "[convertdb] Creating a backup of the " + datastoretype + " DB before starting...");
                        newdb.backup();
                    } catch (Exception ex) {
                        tv.phantombot.console.err.printStackTrace(ex);
                    }
                }
                olddb.tables().stream()
                        .filter(t -> t.getName().toLowerCase().startsWith(DataStore.PREFIX.toLowerCase())
                                || t.getName().toLowerCase().startsWith(Datastore2.PREFIX.toLowerCase()))
                        .forEach(oldtable -> {
                            tv.phantombot.console.out
                                    .println("[convertdb] Converting table " + oldtable.getName() + "...");
                            try {
                                Optional<Table<?>> onewtable = newdb.tables().stream()
                                        .filter(t -> t.getName().equalsIgnoreCase(oldtable.getName())).findFirst();
                                if (!onewtable.isPresent()) {
                                    CreateTableElementListStep cr = newdb.dslContext()
                                            .createTableIfNotExists(oldtable.getName());
                                    org.jooq.Field<?>[] fields = oldtable.fields();
                                    for (org.jooq.Field<?> field : fields) {
                                        DataType<?> type = field.getDataType();
                                        if (type.getSQLDataType() == SQLDataType.VARCHAR && type.length() > 2000) {
                                            cr.column(field.getName(), this.datastore2Provider.getObject().longTextDataType());
                                        } else {
                                            cr.column(field);
                                        }
                                    }
                                    UniqueKey<?> primaryKey = oldtable.getPrimaryKey();
                                    if (primaryKey != null && !primaryKey.getFields().isEmpty()) {
                                        cr = cr.primaryKey(primaryKey.getFields());
                                    }
                                    tv.phantombot.console.debug.println(cr.getSQL());
                                    cr.execute();
                                    List<Index> indexes = oldtable.getIndexes();
                                    if (!indexes.isEmpty()) {
                                        indexes.forEach(index -> {
                                            CreateIndexStep cii;
                                            if (index.getUnique()) {
                                                cii = newdb.dslContext().createUniqueIndexIfNotExists(index.getName());
                                            } else {
                                                cii = newdb.dslContext().createIndexIfNotExists(index.getName());
                                            }
                                            CreateIndexIncludeStep ci = cii.on(oldtable.getName(),
                                                    index.getFields().stream().map(f -> f.getName()).toList());
                                            DDLQuery cid = ci;
                                            if (index.getWhere() != null) {
                                                cid = ci.where(index.getWhere());
                                            }
                                            cid.execute();
                                        });
                                    }
                                    newdb.invalidateTableCache();
                                    onewtable = newdb.tables().stream()
                                            .filter(t -> t.getName().equalsIgnoreCase(oldtable.getName())).findFirst();
                                }
                                final Table<?> newtable = onewtable.get();
                                newdb.dslContext().transaction(c -> {
                                    try {
                                        c.dsl().deleteFrom(newtable).execute();
                                        olddb.dslContext()
                                                .selectFrom(oldtable).fetch().stream().forEach(oldrecord -> {
                                                    try {
                                                        final org.jooq.Record newrecord = newdb.dslContext()
                                                                .newRecord(newtable);
                                                        newrecord.fromArray(oldrecord.intoArray());
                                                        newrecord.changed(true);
                                                        c.dsl().insertInto(newtable).set(newrecord).execute();
                                                    } catch (Exception ex) {
                                                        tv.phantombot.console.err.printStackTrace(ex);
                                                    }
                                                });
                                    } catch (Exception ex) {
                                        tv.phantombot.console.err.printStackTrace(ex);
                                    }
                                });
                            } catch (Exception ex) {
                                tv.phantombot.console.err.printStackTrace(ex);
                            }
                        });
                for (int i = 0; i < 5; i++) {
                    tv.phantombot.console.out.println("");
                    tv.phantombot.console.out.println("[convertdb] Conversion complete...");
                    tv.phantombot.console.out.println("[convertdb] Please restart the bot to load the new data");
                    tv.phantombot.console.out.println("");
                }
            } catch (Exception ex) {
                tv.phantombot.console.err.printStackTrace(ex);
            }

            return;
        }
    }

    /**
     * Method to export a Java list to a csv file.
     *
     * @param headers
     * @param values
     * @param fileName
     */
    private static void toCSV(String[] headers, List<String[]> values, String fileName) {
        StringBuilder builder = new StringBuilder();
        FileOutputStream stream = null;

        // Append the headers.
        builder.append(String.join(",", headers)).append("\n");

        // Append all values.
        values.forEach((value) -> {
            builder.append(String.join(",", value)).append("\n");
        });

        // Write the data to a file.
        try {
            // Create a new stream.
            stream = new FileOutputStream(new File(fileName));

            // Write the content.
            stream.write(builder.toString().getBytes(Charset.forName("UTF-8")));
            stream.flush();
        } catch (IOException ex) {
            tv.phantombot.console.err.println("Failed writing data to file [IOException]: " + ex.getMessage());
        } catch (SecurityException ex) {
            tv.phantombot.console.err.println("Failed writing data to file [SecurityException]: " + ex.getMessage());
        } finally {
            if (stream != null) {
                try {
                    stream.close();
                } catch (IOException ex) {
                    tv.phantombot.console.err.printStackTrace(ex);
                }
            }
        }
    }
}
