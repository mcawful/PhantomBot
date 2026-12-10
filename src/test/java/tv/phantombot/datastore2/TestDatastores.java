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

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.jooq.ExecuteContext;
import org.jooq.ExecuteListener;
import org.jooq.exception.DataAccessException;
import org.jooq.impl.DefaultExecuteListenerProvider;

import tv.phantombot.config.CaselessProperties;
import tv.phantombot.console.Logger;
import tv.phantombot.datastore.DatastoreSettings;
import tv.phantombot.util.Reflect;

/**
 * Loads a real datastore for the database tests, the way the bot does at startup
 * <p>
 * The datastore is made in {@code config/} of the working folder, which is emptied first. The records and tables of the bot
 * reach it through {@link Datastore2#current()}, so a JVM loads one datastore; the database tests run each class in a JVM of
 * its own
 *
 * @author mcawful
 */
public final class TestDatastores {

    private TestDatastores() {
    }

    /**
     * Empties {@code config/} and {@code dbbackup/}, then loads the datastore and creates the tables of the bot, through the
     * same factory method as the bot
     *
     * @param type the {@code datastore} setting, such as {@code H2Store2} or {@code SQLiteStore2}
     * @return the datastore, which is also {@link Datastore2#current()}
     * @throws Exception if the folders can not be emptied or the datastore can not be loaded
     */
    public static Datastore2 load(String type) throws Exception {
        delete(Path.of("config"));
        delete(Path.of("dbbackup"));
        Files.createDirectories(Path.of("config"));
        CaselessProperties caselessProperties = CaselessProperties.instance();
        caselessProperties.setProperty("datastore", type);
        Constructor<Reflect> reflect = Reflect.class.getDeclaredConstructor(Logger.class);
        reflect.setAccessible(true);
        return new Datastore2.Datastore2Factory().datastore2(caselessProperties, new DatastoreSettings(caselessProperties),
                reflect.newInstance(Logger.instance()));
    }

    /**
     * Deletes a folder and everything in it, if it exists
     *
     * @param folder the folder
     * @throws IOException if something in it can not be deleted
     */
    private static void delete(Path folder) throws IOException {
        if (!Files.exists(folder)) {
            return;
        }

        try (Stream<Path> paths = Files.walk(folder)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }

    /**
     * Makes the next statement whose SQL matches a pattern fail, as a lost connection or a full disk would
     */
    public static final class FailNext implements ExecuteListener {

        private static final long serialVersionUID = 1L;

        /**
         * The pattern of the statement to fail; {@code null} when nothing is to fail
         */
        private transient volatile Pattern pattern;

        /**
         * Adds a listener to the datastore's {@code DSLContext}; records made from then on carry it too
         *
         * @param datastore2 the datastore
         * @return the listener
         */
        public static FailNext install(Datastore2 datastore2) {
            FailNext failNext = new FailNext();
            datastore2.dslContext().configuration().set(new DefaultExecuteListenerProvider(failNext));
            return failNext;
        }

        /**
         * Makes the next statement whose SQL contains a match of a pattern fail, once
         *
         * @param regex the pattern, matched case-insensitively
         */
        public void failNext(String regex) {
            this.pattern = Pattern.compile(regex, Pattern.CASE_INSENSITIVE);
        }

        /**
         * Makes nothing fail
         */
        public void clear() {
            this.pattern = null;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void executeStart(ExecuteContext ctx) {
            Pattern current = this.pattern;
            if (current != null && ctx.sql() != null && current.matcher(ctx.sql()).find()) {
                this.pattern = null;
                throw new DataAccessException("A made-up failure of: " + ctx.sql());
            }
        }
    }
}
