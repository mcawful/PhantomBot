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

import java.io.File;
import java.util.Iterator;
import java.util.concurrent.TimeUnit;

import org.apache.commons.io.FileUtils;
import org.apache.commons.io.filefilter.WildcardFileFilter;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import tv.phantombot.config.CaselessProperties;
import tv.phantombot.datastore2.Datastore2;
import tv.phantombot.scheduling.ExecutorService;

/**
 * Backs up the database to the {@code ./dbbackup} folder every so often, and deletes the old backups
 *
 * @author mcawful
 */
@Component
public final class DatabaseBackupService {

    private final CaselessProperties caselessProperties;
    private final ObjectProvider<Datastore2> datastore2Provider;

    /**
     * Constructor
     *
     * @param caselessProperties the {@link CaselessProperties}
     * @param datastore2Provider provides the {@link Datastore2}
     */
    DatabaseBackupService(CaselessProperties caselessProperties, ObjectProvider<Datastore2> datastore2Provider) {
        this.caselessProperties = caselessProperties;
        this.datastore2Provider = datastore2Provider;
    }

    /**
     * Starts the backups, with the first one right away, if they are turned on and the database supports them
     */
    public void start() {
        /* Perform SQLite datbase backups. */
        /**
         * @botproperty backupdbauto - If `true`, the database is backed up to the ./backups folder every so often. Default is based on preference of the driver. SQLiteStore2 and H2Store2 default to `true`
         * @botpropertycatsort backupdbauto 400 30 Datastore
         * @botpropertyrestart backupdbauto
         */
        if (!this.caselessProperties.getPropertyAsBoolean("backupdbauto", this.caselessProperties.getPropertyAsBoolean("backupsqliteauto", this.datastore2Provider.getObject().defaultBackupPreference()))) {
            return;
        }

        tv.phantombot.console.debug.println("Backup on boot");
        if (!this.datastore2Provider.getObject().supportsBackup()) {
            return;
        }

        ExecutorService.scheduleAtFixedRate(() -> {
            this.datastore2Provider.getObject().backup("phantombot.auto." + this.datastore2Provider.getObject().backupFileName());

            try {
                Iterator<File> dirIterator = FileUtils.iterateFiles(new File("./dbbackup"), WildcardFileFilter.builder().setWildcards("phantombot.auto.*").get(), null);
                while (dirIterator.hasNext()) {
                    File backupFile = dirIterator.next();
                    /**
                     * @botproperty backupdbkeepdays - The number of days before a DB backup is deleted. Default `5`
                     * @botpropertycatsort backupdbkeepdays 410 30 Datastore
                     */
                    if (FileUtils.isFileOlder(backupFile, (System.currentTimeMillis() - (long) (this.caselessProperties.getPropertyAsInt("backupdbkeepdays", this.caselessProperties.getPropertyAsInt("backupsqlitekeepdays", 5)) * 864e5)))) {
                        FileUtils.deleteQuietly(backupFile);
                    }
                }
            } catch (Exception ex) {
                tv.phantombot.console.err.println("Failed to clean up database backup directory: " + ex.getMessage());
            }
            /**
             * @botproperty backupdbhourfrequency - The number of hours between DB backups, if enabled. Default `24`
             * @botpropertycatsort backupdbhourfrequency 420 30 Datastore
             * @botpropertyrestart backupdbhourfrequency
             */
        }, 0, this.caselessProperties.getPropertyAsInt("backupdbhourfrequency", this.caselessProperties.getPropertyAsInt("backupsqlitehourfrequency", 24)), TimeUnit.HOURS);
    }
}
