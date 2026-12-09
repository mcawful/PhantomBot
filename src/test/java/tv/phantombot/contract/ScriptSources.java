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
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

/**
 * Reads the shipped scripts for the contract tests, and answers what a script can reach on a Java class
 *
 * @author mcawful
 */
final class ScriptSources {

    /**
     * The project folder, from the {@code phantombot.project} system property that the build sets; the working folder otherwise
     */
    static final Path PROJECT = Paths.get(System.getProperty("phantombot.project", "."));

    /**
     * The folder holding the shipped scripts
     */
    static final Path SCRIPTS = PROJECT.resolve("javascript-source");

    /**
     * The folder holding scripts that are not shipped but copied in by hand, such as the stress tools
     */
    static final Path DEVELOPMENT_SCRIPTS = PROJECT.resolve(Paths.get("development-resources", "javascript-source"));

    /**
     * The folder holding the Java sources
     */
    static final Path JAVA_SOURCES = PROJECT.resolve(Paths.get("src", "main", "java"));

    /**
     * A shipped script
     *
     * @param path the path of the script, relative to the project folder, with forward slashes
     * @param text the text of the script as it is on disk
     * @param code the text with comments, and the contents of strings and regular expressions, replaced by spaces
     */
    record Script(String path, String text, String code) {

        /**
         * Returns the line number of a position in the script
         *
         * @param index a position in {@link #text()} or {@link #code()}
         * @return the line number, starting at 1
         */
        int line(int index) {
            int line = 1;
            for (int i = 0; i < index; i++) {
                if (this.text.charAt(i) == '\n') {
                    line++;
                }
            }
            return line;
        }

        /**
         * Returns a location for a failure message
         *
         * @param index a position in the script
         * @return the path and line number
         */
        String at(int index) {
            return this.path + ":" + this.line(index);
        }
    }

    private ScriptSources() {
    }

    /**
     * Reads every shipped script, then the scripts under {@link #DEVELOPMENT_SCRIPTS}
     *
     * @return the scripts, sorted by path within each folder
     */
    static List<Script> scripts() {
        List<Script> scripts = new ArrayList<>();
        for (Path folder : List.of(SCRIPTS, DEVELOPMENT_SCRIPTS)) {
            try (Stream<Path> files = Files.walk(folder)) {
                for (Path file : files.filter(p -> p.toString().endsWith(".js")).sorted().toList()) {
                    String text = Files.readString(file, StandardCharsets.UTF_8);
                    scripts.add(new Script(PROJECT.relativize(file).toString().replace('\\', '/'), text, strip(text)));
                }
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        }
        return scripts;
    }

    /**
     * Reads every Java source file of the bot
     *
     * @return the text of each file
     */
    static List<String> javaSources() {
        List<String> sources = new ArrayList<>();
        try (Stream<Path> files = Files.walk(JAVA_SOURCES)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).sorted().toList()) {
                sources.add(Files.readString(file, StandardCharsets.UTF_8));
            }
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        return sources;
    }

    /**
     * Replaces comments, and the contents of strings, template literals and regular expressions, with spaces. Line breaks and the
     * length of the text are kept, so positions match the original text
     *
     * @param src the script
     * @return the script without comments or literal text
     */
    static String strip(String src) {
        char[] out = src.toCharArray();
        int n = src.length();
        int i = 0;
        char last = 0;
        while (i < n) {
            char c = src.charAt(i);
            if (c == '/' && i + 1 < n && src.charAt(i + 1) == '/') {
                int j = src.indexOf('\n', i);
                j = j < 0 ? n : j;
                Arrays.fill(out, i, j, ' ');
                i = j;
            } else if (c == '/' && i + 1 < n && src.charAt(i + 1) == '*') {
                int j = src.indexOf("*/", i + 2);
                j = j < 0 ? n : j + 2;
                blank(out, i, j);
                i = j;
            } else if (c == '\'' || c == '"' || c == '`') {
                int j = i + 1;
                while (j < n && src.charAt(j) != c) {
                    if (src.charAt(j) == '\\') {
                        j++;
                    } else if (src.charAt(j) == '\n' && c != '`') {
                        break;
                    }
                    j++;
                }
                blank(out, i + 1, Math.min(j, n));
                i = j + 1;
                last = c;
            } else if (c == '/' && (last == 0 || "(,=:[!&|?{};+-*%<>~^".indexOf(last) >= 0)) {
                int j = i + 1;
                boolean inClass = false;
                while (j < n && src.charAt(j) != '\n') {
                    char r = src.charAt(j);
                    if (r == '\\') {
                        j += 2;
                        continue;
                    }
                    if (r == '[') {
                        inClass = true;
                    } else if (r == ']') {
                        inClass = false;
                    } else if (r == '/' && !inClass) {
                        break;
                    }
                    j++;
                }
                Arrays.fill(out, i + 1, Math.min(j, n), ' ');
                i = j + 1;
                last = '/';
            } else {
                if (!Character.isWhitespace(c)) {
                    last = c;
                }
                i++;
            }
        }
        return new String(out);
    }

    private static void blank(char[] out, int from, int to) {
        for (int k = from; k < to; k++) {
            if (out[k] != '\n') {
                out[k] = ' ';
            }
        }
    }

    /**
     * Returns the public methods of a class with a name, including inherited ones
     *
     * @param type the class
     * @param name the method name
     * @param staticOnly {@code true} to return only static methods
     * @return the methods
     */
    static List<Method> methods(Class<?> type, String name, boolean staticOnly) {
        return Arrays.stream(type.getMethods())
                .filter(m -> m.getName().equals(name) && (!staticOnly || Modifier.isStatic(m.getModifiers())))
                .toList();
    }

    /**
     * Returns whether a script can read a member of a class: a public method or field with that name, or a bean property with a
     * public {@code get} or {@code is} method. Rhino offers only static members on a class and every public member on an object
     *
     * @param type the class
     * @param name the member name
     * @param staticOnly {@code true} when the script reads the member on the class rather than on an object
     * @return {@code true} if the member exists
     */
    static boolean hasMember(Class<?> type, String name, boolean staticOnly) {
        if (!methods(type, name, staticOnly).isEmpty()) {
            return true;
        }
        for (Field field : type.getFields()) {
            if (field.getName().equals(name) && (!staticOnly || Modifier.isStatic(field.getModifiers()))) {
                return true;
            }
        }
        String bean = Character.toUpperCase(name.charAt(0)) + name.substring(1);
        for (Method method : type.getMethods()) {
            if ((method.getName().equals("get" + bean) || method.getName().equals("is" + bean)) && method.getParameterCount() == 0
                    && (!staticOnly || Modifier.isStatic(method.getModifiers()))) {
                return true;
            }
        }
        return false;
    }
}
