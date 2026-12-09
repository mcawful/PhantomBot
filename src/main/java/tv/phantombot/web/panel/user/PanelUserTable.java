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

import java.util.Optional;

import org.jooq.Table;
import org.jooq.TableField;
import org.jooq.UniqueKey;
import org.jooq.impl.DSL;
import org.jooq.impl.Internal;
import org.jooq.impl.SQLDataType;
import org.jooq.impl.TableImpl;
import org.json.JSONObject;

import tv.phantombot.datastore.DataStore;
import tv.phantombot.datastore2.Datastore2;
import tv.phantombot.datastore2.meta.TableVersion;
import tv.phantombot.datastore2.meta.TableVersionRecord;


/**
 * Stores panel login information
 *
 * @author gmt2001
 */
public final class PanelUserTable extends TableImpl<PanelUser> {
    /**
     * Instance, made on first use so that a use before the datastore is loaded fails only that once
     */
    private static volatile PanelUserTable instance = null;

    /**
     * Table name in the database
     */
    private static final String TABLENAME = Datastore2.PREFIX + "PanelUser";

    /**
     * Provides an instance of {@link PanelUserTable}
     *
     * @return an instance of {@link PanelUserTable}
     */
    public static PanelUserTable instance() {
        PanelUserTable table = instance;
        if (table == null) {
            synchronized (PanelUserTable.class) {
                table = instance;
                if (table == null) {
                    table = new PanelUserTable();
                    instance = table;
                }
            }
        }
        return table;
    }

    /**
     * The class holding records for this table
     */
    @Override
    public Class<PanelUser> getRecordType() {
        return PanelUser.class;
    }

    /**
     * Username
     */
    public final TableField<PanelUser, String> USERNAME = createField(DSL.name("username"), SQLDataType.VARCHAR(255).nullable(false), this, "");
    /**
     * Hashed Password
     */
    public final TableField<PanelUser, String> PASSWORD = createField(DSL.name("password"), SQLDataType.VARCHAR(64).nullable(false), this, "");
    /**
     * WS Token
     */
    public final TableField<PanelUser, String> TOKEN = createField(DSL.name("token"), SQLDataType.VARCHAR(30).nullable(true), this, "");
    /**
     * Permissions in JSON format
     */
    public final TableField<PanelUser, PermissionMap> PERMISSIONS = createField(DSL.name("permissions"), PermissionConverter.permissionMap().nullable(false), this, "");
    /**
     * If the account is enabled
     */
    public final TableField<PanelUser, Boolean> ENABLED = createField(DSL.name("enabled"), SQLDataType.BOOLEAN.nullable(false).defaultValue(false), this, "");
    /**
     * Account creation date
     */
    public final TableField<PanelUser, Long> CREATIONDATE = createField(DSL.name("creationDate"), SQLDataType.BIGINT.nullable(false), this, "");
    /**
     * Timestamp of last login
     */
    public final TableField<PanelUser, Long> LASTLOGIN = createField(DSL.name("lastLogin"), SQLDataType.BIGINT.nullable(false).defaultValue(-1L), this, "");
    /**
     * If {@code false}, {@link #PASSWORD} is only a temporary password and must be changed at next login
     */
    public final TableField<PanelUser, Boolean> HASSETPASSWORD = createField(DSL.name("hasSetPassword"), SQLDataType.BOOLEAN.nullable(false).defaultValue(false), this, "");

    /**
     * Constructor
     */
    private PanelUserTable() {
        super(DSL.name(TABLENAME));
    }

    /**
     * The primary key constraint
     *
     * @return the key
     */
    @Override
    public UniqueKey<PanelUser> getPrimaryKey() {
        return Internal.createUniqueKey(this, DSL.name(TABLENAME + "_PK"), this.USERNAME);
    }

    /**
     * Checks if the database table for {@link PanelUser} exists, and creates it if it is missing
     * <p>
     * Then moves the users of an older bot out of the {@code panelUsers} table
     *
     * @param datastore2 the datastore
     * @param dataStore the {@link DataStore}, for the older users
     */
    public void createIfMissing(Datastore2 datastore2, DataStore dataStore) {
        Optional<Table<?>> table = datastore2.findTable(TABLENAME);

        TableVersionRecord tvrecord = datastore2.dslContext().fetchOne(TableVersion.instance(), TableVersion.instance().TABLE.eq(TABLENAME));

        long version = tvrecord == null ? 0L : tvrecord.version();

        if (!table.isPresent() || version < PanelUser.serialVersionUID) {
            try {
                datastore2.dslContext().createTableIfNotExists(TABLENAME)
                    .column(PanelUserTable.instance().USERNAME)
                    .column(PanelUserTable.instance().PASSWORD)
                    .column(PanelUserTable.instance().TOKEN)
                    .column(PanelUserTable.instance().PERMISSIONS)
                    .column(PanelUserTable.instance().ENABLED)
                    .column(PanelUserTable.instance().CREATIONDATE)
                    .column(PanelUserTable.instance().LASTLOGIN)
                    .column(PanelUserTable.instance().HASSETPASSWORD)
                    .primaryKey(PanelUserTable.instance().USERNAME)
                    .unique(PanelUserTable.instance().TOKEN).execute();

                datastore2.invalidateTableCache();
            } catch (Exception ex) {
                tv.phantombot.console.err.printStackTrace(ex);
            }

            try {
                TableVersionRecord record = new TableVersionRecord();
                record.values(PanelUserTable.instance(), PanelUser.serialVersionUID);
                record.merge();
            } catch (Exception ex) {
                tv.phantombot.console.err.printStackTrace(ex);
            }
        }

        upgrade(dataStore);
    }

    /**
     * Upgrades the user database from DataStore to POJO
     *
     * @param datastore the {@link DataStore}
     */
    private static void upgrade(DataStore datastore) {
        if (datastore.FileExists("panelUsers") && !datastore.GetBoolean("updates", "", "installedv3.10.0.0-PanelUser")) {
            String[] keys = datastore.GetKeyList("panelUsers", "");
            for (String key : keys) {
                try {
                    new PanelUser(key, new JSONObject(datastore.GetString("panelUsers", "", key))).doinsert();
                } catch (Exception ex) {
                    tv.phantombot.console.err.println("Failed to convert user " + key);
                    tv.phantombot.console.err.printStackTrace(ex);
                }
            }
            datastore.RemoveFile("panelUsers");
            datastore.SetBoolean("updates", "", "installedv3.10.0.0-PanelUser", true);
        }
    }
}