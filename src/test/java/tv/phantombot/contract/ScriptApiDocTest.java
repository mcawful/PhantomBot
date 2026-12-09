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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import tv.phantombot.script.Script;
import tv.phantombot.script.ScriptApi;
import tv.phantombot.script.ScriptGlobals;
import tv.phantombot.web.overlay.WsAlertsPollsHandler;
import tv.phantombot.web.panel.WsPanelHandler;
import tv.phantombot.web.server.WsFrameHandler;
import tv.phantombot.web.ytplayer.WsYTHandler;

/**
 * Keeps the tables of the Script API page ({@code docs/guides/content/developerdocs/scriptapi.md}) in step with the bot: the
 * {@code $} globals, the hook names, {@code $api} and {@code $script}, the web socket globals and the bot classes scripts may name.
 * The tables sit between {@code <!-- generated name -->} and {@code <!-- end generated -->}; the text around them is written by
 * hand. When the page differs, the test fails; run the tests with {@code -Pupdate.docs} to write the tables instead
 *
 * @author mcawful
 */
class ScriptApiDocTest {

    /**
     * The page, from the project folder
     */
    static final Path PAGE = ScriptSources.PROJECT.resolve(Path.of("docs", "guides", "content", "developerdocs", "scriptapi.md"));

    /**
     * The descriptions of the globals, on the test class path
     */
    private static final String DESCRIPTIONS_FILE = "/contract/script-global-descriptions.txt";

    /**
     * A generated table on the page, with its name
     */
    static final Pattern SECTION = Pattern.compile("(<!-- generated (\\w+) -->\\n)(.*?)(<!-- end generated -->)", Pattern.DOTALL);

    /**
     * The web socket globals and their classes
     */
    private static final Map<String, Class<?>> SOCKETS = socketGlobals();

    /**
     * The page has exactly the generated tables, as the bot is now
     *
     * @throws IOException if the page can not be read or written
     */
    @Test
    void pageMatchesTheBot() throws IOException {
        Map<String, String> tables = tables();
        String original = Files.readString(PAGE, StandardCharsets.UTF_8);
        String page = original.replace("\r\n", "\n");
        Set<String> found = new TreeSet<>();
        Matcher m = SECTION.matcher(page);
        StringBuilder updated = new StringBuilder();
        while (m.find()) {
            found.add(m.group(2));
            String table = tables.get(m.group(2));
            // The blank lines keep the comments from swallowing the table, since the viewer renders HTML in the page
            m.appendReplacement(updated, Matcher.quoteReplacement(m.group(1) + (table == null ? m.group(3) : "\n" + table + "\n")
                    + m.group(4)));
        }
        m.appendTail(updated);
        assertEquals(new TreeSet<>(tables.keySet()), found, "The generated sections on " + PAGE.getFileName()
                + "; a new table needs its generated markers added to the page by hand before -Pupdate.docs can fill it");
        if (Boolean.getBoolean("phantombot.updateDocs")) {
            Files.writeString(PAGE, original.contains("\r\n") ? updated.toString().replace("\n", "\r\n") : updated.toString(),
                    StandardCharsets.UTF_8);
        } else {
            assertEquals(updated.toString(), page, "The Script API page is out of date; run the tests with -Pupdate.docs to update it");
        }
    }

    /**
     * Every global has a description, and every description names a global
     *
     * @throws IOException if the descriptions can not be read
     */
    @Test
    void everyGlobalHasADescription() throws IOException {
        Set<String> globals = ScriptGlobals.GLOBALS.stream().map(ScriptGlobals.Global::name).collect(Collectors.toCollection(TreeSet::new));
        assertEquals(globals, new TreeSet<>(descriptions().keySet()), "The globals in " + DESCRIPTIONS_FILE);
    }

    /**
     * Builds every generated table
     *
     * @return the tables, by section name
     * @throws IOException if a list can not be read
     */
    static Map<String, String> tables() throws IOException {
        Map<String, String> descriptions = descriptions();
        Map<String, String> tables = new LinkedHashMap<>();

        List<String[]> rows = new ArrayList<>();
        for (ScriptGlobals.Global global : ScriptGlobals.GLOBALS) {
            if (!global.isValue()) {
                rows.add(new String[] { code("$." + global.name()), code(global.type().getName()), phase(global),
                    descriptions.getOrDefault(global.name(), "") });
            }
        }
        tables.put("globals", table(new String[] { "Global", "Class", "Given", "What it is" }, rows));

        rows = new ArrayList<>();
        for (ScriptGlobals.Global global : ScriptGlobals.GLOBALS) {
            if (global.isValue()) {
                rows.add(new String[] { code("$." + global.name()), code(global.type().getSimpleName()),
                    descriptions.getOrDefault(global.name(), "") });
            }
        }
        tables.put("values", table(new String[] { "Global", "Type", "What it is" }, rows));

        rows = new ArrayList<>();
        for (Map.Entry<String, List<String>> hook : EventHookNamesTest.hooks().entrySet()) {
            rows.add(new String[] { code(hook.getKey()), code(String.join(", ", hook.getValue())) });
        }
        tables.put("hooks", table(new String[] { "Hook", "Event class" }, rows));

        tables.put("api", methodTable(ScriptApi.class));
        tables.put("script", methodTable(Script.class));

        rows = new ArrayList<>();
        for (Map.Entry<String, Class<?>> socket : SOCKETS.entrySet()) {
            for (Method method : methods(socket.getValue())) {
                if (!isFrameHandlerMethod(method)) {
                    rows.add(new String[] { code("$." + socket.getKey()), code(signature(method)),
                        code(method.getReturnType().getSimpleName()) });
                }
            }
        }
        tables.put("sockets", table(new String[] { "Global", "Method", "Returns" }, rows));

        rows = new ArrayList<>();
        for (ScriptJavaAllowList.Entry entry : ScriptJavaAllowList.entries()) {
            rows.add(new String[] { code(entry.name()), entry.description() });
        }
        tables.put("java", table(new String[] { "Class or package", "What scripts use it for" }, rows));
        return tables;
    }

    /**
     * Reads the descriptions of the globals
     *
     * @return the descriptions, by name
     * @throws IOException if the file can not be read
     */
    private static Map<String, String> descriptions() throws IOException {
        Map<String, String> descriptions = new LinkedHashMap<>();
        try (InputStream in = ScriptApiDocTest.class.getResourceAsStream(DESCRIPTIONS_FILE)) {
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
                line = line.trim();
                if (!line.isEmpty() && !line.startsWith("#")) {
                    int space = line.indexOf(' ');
                    if (space < 0) {
                        throw new IllegalStateException("A line of " + DESCRIPTIONS_FILE + " has no description: " + line);
                    }
                    descriptions.put(line.substring(0, space), line.substring(space + 1).trim());
                }
            }
        }
        return descriptions;
    }

    /**
     * Finds the globals that are web sockets
     *
     * @return the names and classes, in the order of {@link ScriptGlobals#GLOBALS}
     */
    private static Map<String, Class<?>> socketGlobals() {
        Set<Class<?>> sockets = Set.of(WsPanelHandler.class, WsAlertsPollsHandler.class, WsYTHandler.class);
        Map<String, Class<?>> found = new LinkedHashMap<>();
        ScriptGlobals.GLOBALS.stream().filter(global -> sockets.contains(global.type()))
                .forEach(global -> found.put(global.name(), global.type()));
        return found;
    }

    /**
     * Says when a global is given
     *
     * @param global the global
     * @return the text
     */
    private static String phase(ScriptGlobals.Global global) {
        String when = global.phase() == ScriptGlobals.Phase.START ? "At start" : "After the channel join";
        return global.mayBeNull() ? when + ", may be null" : when;
    }

    /**
     * Builds a table of a class's public instance methods
     *
     * @param type the class
     * @return the table
     */
    private static String methodTable(Class<?> type) {
        List<String[]> rows = new ArrayList<>();
        for (Method method : methods(type)) {
            rows.add(new String[] { code(signature(method)), code(method.getReturnType().getSimpleName()) });
        }
        return table(new String[] { "Method", "Returns" }, rows);
    }

    /**
     * Lists the public instance methods a class declares or inherits from a class of the bot, leaving out those of
     * {@link Object}, sorted by name and then by their parameters
     *
     * @param type the class
     * @return the methods
     */
    private static List<Method> methods(Class<?> type) {
        return Arrays.stream(type.getMethods())
                .filter(method -> !Modifier.isStatic(method.getModifiers()) && method.getDeclaringClass() != Object.class)
                .filter(method -> !Set.of("equals", "hashCode", "toString").contains(method.getName()))
                .sorted(Comparator.comparing(Method::getName).thenComparing(ScriptApiDocTest::signature)).toList();
    }

    /**
     * Indicates if a method is one every web socket handler has, which the bot calls rather than the scripts
     *
     * @param method the method
     * @return {@code true} if {@link WsFrameHandler} has it
     */
    private static boolean isFrameHandlerMethod(Method method) {
        try {
            WsFrameHandler.class.getMethod(method.getName(), method.getParameterTypes());
            return true;
        } catch (NoSuchMethodException ex) {
            return false;
        }
    }

    /**
     * Writes a method as its name and the simple names of its parameter types
     *
     * @param method the method
     * @return the text
     */
    private static String signature(Method method) {
        return method.getName() + "(" + Arrays.stream(method.getParameterTypes()).map(Class::getSimpleName).collect(Collectors.joining(", "))
                + ")";
    }

    /**
     * Puts text in backticks
     *
     * @param text the text
     * @return the text as code
     */
    private static String code(String text) {
        return "`" + text + "`";
    }

    /**
     * Writes a Markdown table
     *
     * @param header the column names
     * @param rows the rows
     * @return the table, ending with a line break
     */
    private static String table(String[] header, List<String[]> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append("| ").append(String.join(" | ", header)).append(" |\n|");
        for (int i = 0; i < header.length; i++) {
            sb.append(" :--- |");
        }
        sb.append('\n');
        for (String[] row : rows) {
            assertTrue(Arrays.stream(row).noneMatch(cell -> cell.contains("|")), "A table cell contains |: " + Arrays.toString(row));
            sb.append("| ").append(String.join(" | ", row)).append(" |\n");
        }
        return sb.toString();
    }
}
