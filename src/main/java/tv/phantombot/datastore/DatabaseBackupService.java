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

import tv.phantombot.datastore2.Datastore2;
import tv.phantombot.scheduling.ExecutorService;

/**
 * Backs up the database to the {@code ./dbbackup} folder every so often, and deletes the old backups
 *
 * @author mcawful
 */
@Component
public final class DatabaseBackupService {

    private final DatastoreSettings datastoreSettings;
    private final ObjectProvider<Datastore2> datastore2Provider;

    /**
     * Constructor
     *
     * @param datastoreSettings the {@link DatastoreSettings}
     * @param datastore2Provider provides the {@link Datastore2}
     */
    DatabaseBackupService(DatastoreSettings datastoreSettings, ObjectProvider<Datastore2> datastore2Provider) {
        this.datastoreSettings = datastoreSettings;
        this.datastore2Provider = datastore2Provider;
    }

    /**
     * Starts the backups, with the first one right away, if they are turned on and the database supports them
     */
    public void start() {
        /* Perform SQLite datbase backups. */
        if (!this.datastoreSettings.backupDbAuto(this.datastore2Provider.getObject().defaultBackupPreference())) {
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
                    if (FileUtils.isFileOlder(backupFile, (System.currentTimeMillis() - (long) (this.datastoreSettings.backupDbKeepDays() * 864e5)))) {
                        FileUtils.deleteQuietly(backupFile);
                    }
                }
            } catch (Exception ex) {
                tv.phantombot.console.err.println("Failed to clean up database backup directory: " + ex.getMessage());
            }
        }, 0, this.datastoreSettings.backupDbHourFrequency(), TimeUnit.HOURS);
    }
}
