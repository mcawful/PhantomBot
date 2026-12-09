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
package tv.phantombot.contract;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads the list of the bot's own classes that scripts may name through {@code Packages}
 *
 * @author mcawful
 */
final class ScriptJavaAllowList {

    /**
     * The list, on the test class path
     */
    private static final String FILE = "/contract/script-java-allowlist.txt";

    /**
     * The package every class of the bot is in
     */
    static final String BOT_PACKAGE = "tv.phantombot.";

    /**
     * One line of the list
     *
     * @param name a class's canonical name, or a package followed by {@code .*}
     * @param description what scripts use it for
     */
    record Entry(String name, String description) {

        /**
         * Indicates if this line names a package rather than a class
         *
         * @return {@code true} for a package
         */
        boolean isPackage() {
            return this.name.endsWith(".*");
        }

        /**
         * Indicates if this line allows a class
         *
         * @param type the class
         * @return {@code true} if it is the class named, or in the package named or a package below it
         */
        boolean allows(Class<?> type) {
            String canonical = type.getCanonicalName();
            if (canonical == null) {
                return false;
            }
            return this.isPackage() ? canonical.startsWith(this.name.substring(0, this.name.length() - 1)) : canonical.equals(this.name);
        }
    }

    private ScriptJavaAllowList() {
    }

    /**
     * Reads the list
     *
     * @return the lines, in the order of the file
     */
    static List<Entry> entries() {
        List<Entry> entries = new ArrayList<>();
        try (InputStream in = ScriptJavaAllowList.class.getResourceAsStream(FILE)) {
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                int space = line.indexOf(' ');
                if (space < 0) {
                    throw new IllegalStateException("A line of " + FILE + " has no description: " + line);
                }
                entries.add(new Entry(line.substring(0, space), line.substring(space + 1).trim()));
            }
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        return entries;
    }

    /**
     * Indicates if scripts may name a class: any class outside the bot, or a class of the bot on the list
     *
     * @param entries the list
     * @param type the class
     * @return {@code true} if they may
     */
    static boolean allows(List<Entry> entries, Class<?> type) {
        return !type.getName().startsWith(BOT_PACKAGE) || entries.stream().anyMatch(entry -> entry.allows(type));
    }
}
