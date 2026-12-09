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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import tv.phantombot.script.ScriptGlobals;

/**
 * Checks the names on the page for updating custom scripts ({@code docs/guides/content/developerdocs/scriptmigration.md}). Its
 * tables were written once, from the classes of the bot before the restructure; this test keeps them true: an old class name
 * no longer loads, and every class, member and {@code $} global the page says to use instead exists
 *
 * @author mcawful
 */
class MigrationNotesTest {

    /**
     * The page, from the project folder
     */
    private static final Path PAGE = ScriptSources.PROJECT.resolve(Path.of("docs", "guides", "content", "developerdocs",
            "scriptmigration.md"));

    /**
     * A checked table on the page, with its name
     */
    private static final Pattern SECTION = Pattern.compile("<!-- checked (\\w+) -->\\n(.*?)<!-- end checked -->", Pattern.DOTALL);

    /**
     * A code span
     */
    private static final Pattern CODE = Pattern.compile("`([^`]+)`");

    /**
     * A name of the bot's Java code in a code span, optionally after {@code Packages.}, up to a call
     */
    private static final Pattern JAVA_NAME = Pattern.compile("^(?:Packages\\.)?(tv\\.phantombot\\.[\\w.]+)");

    /**
     * A {@code $} global in a code span
     */
    private static final Pattern GLOBAL = Pattern.compile("^\\$\\.(\\w+)");

    /**
     * A {@code $} name a script assigns
     */
    private static final Pattern ASSIGNED = Pattern.compile("\\$\\.(\\w+)\\s*=[^=]");

    /**
     * The old names in the first column of the tables of moved and removed classes do not load
     *
     * @throws IOException if the page can not be read
     */
    @Test
    void oldClassNamesAreGone() throws IOException {
        Map<String, List<List<String>>> sections = sections();
        List<String> loading = new ArrayList<>();
        int checked = 0;
        for (String name : List.of("moved", "removed")) {
            for (List<String> row : sections.get(name)) {
                String old = code(row.get(0)).get(0);
                checked++;
                if (loads(old)) {
                    loading.add(old);
                }
            }
        }
        assertTrue(checked > 200, "Expected more than 200 old classes on the page, found " + checked);
        assertTrue(loading.isEmpty(), "Old class names on the migration page that still load: " + loading);
    }

    /**
     * Every class of the bot, member and {@code $} global named after the first column exists
     *
     * @throws IOException if the page can not be read
     */
    @Test
    void newNamesExist() throws IOException {
        Set<String> globals = globals();
        Set<String> problems = new TreeSet<>();
        int checked = 0;
        for (Map.Entry<String, List<List<String>>> section : sections().entrySet()) {
            for (List<String> row : section.getValue()) {
                for (String cell : row.subList(1, row.size())) {
                    for (String code : code(cell)) {
                        Matcher java = JAVA_NAME.matcher(code);
                        Matcher global = GLOBAL.matcher(code);
                        if (java.find()) {
                            checked++;
                            String problem = checkJava(java.group(1));
                            if (problem != null) {
                                problems.add(section.getKey() + ": " + code + ": " + problem);
                            }
                        } else if (global.find()) {
                            checked++;
                            if (!globals.contains(global.group(1))) {
                                problems.add(section.getKey() + ": " + code + ": no such $ global");
                            }
                        }
                    }
                }
            }
        }
        assertTrue(checked > 250, "Expected more than 250 names to check on the page, found " + checked);
        assertTrue(problems.isEmpty(), "Names on the migration page that do not exist:\n" + String.join("\n", problems));
    }

    /**
     * The page has the checked tables this test reads
     *
     * @throws IOException if the page can not be read
     */
    @Test
    void pageHasTheCheckedTables() throws IOException {
        assertEquals(Set.of("singletons", "phantombot", "members", "removed", "moved"), sections().keySet());
    }

    /**
     * Reads the checked tables
     *
     * @return the rows of each table, as their cells, by name
     * @throws IOException if the page can not be read
     */
    private static Map<String, List<List<String>>> sections() throws IOException {
        String page = Files.readString(PAGE, StandardCharsets.UTF_8).replace("\r\n", "\n");
        Map<String, List<List<String>>> sections = new LinkedHashMap<>();
        Matcher m = SECTION.matcher(page);
        while (m.find()) {
            List<List<String>> rows = new ArrayList<>();
            List<String> lines = m.group(2).lines().filter(line -> line.startsWith("| ")).toList();
            // After the header and the line under it
            for (String line : lines.subList(2, lines.size())) {
                rows.add(Arrays.stream(line.substring(2, line.length() - 2).split(" \\| ")).map(String::trim).toList());
            }
            sections.put(m.group(1), rows);
        }
        return sections;
    }

    /**
     * Lists the code spans of a cell
     *
     * @param cell the cell
     * @return the text of each code span
     */
    private static List<String> code(String cell) {
        List<String> spans = new ArrayList<>();
        Matcher m = CODE.matcher(cell);
        while (m.find()) {
            spans.add(m.group(1));
        }
        return spans;
    }

    /**
     * Lists the {@code $} names scripts can use: the globals of the bot, and the names the shipped scripts assign
     *
     * @return the names
     */
    private static Set<String> globals() {
        Set<String> names = ScriptGlobals.GLOBALS.stream().map(ScriptGlobals.Global::name).collect(Collectors.toCollection(TreeSet::new));
        for (ScriptSources.Script script : ScriptSources.scripts()) {
            Matcher m = ASSIGNED.matcher(script.code());
            while (m.find()) {
                names.add(m.group(1));
            }
        }
        return names;
    }

    /**
     * Indicates if a dotted name is a class
     *
     * @param name the name, with dots between nested classes too
     * @return {@code true} if it loads
     */
    private static boolean loads(String name) {
        ScriptJavaReferencesTest.Resolved resolved = ScriptJavaReferencesTest.resolve(Arrays.asList(name.split("\\.")));
        return resolved != null && resolved.rest().isEmpty();
    }

    /**
     * Checks a name of the bot's Java code: a class, or a class and one of its members
     *
     * @param name the dotted name
     * @return a description of the problem, or {@code null} if it exists
     */
    private static String checkJava(String name) {
        ScriptJavaReferencesTest.Resolved resolved = ScriptJavaReferencesTest.resolve(Arrays.asList(name.split("\\.")));
        if (resolved == null) {
            return "no such class";
        }
        if (resolved.rest().size() > 1) {
            return "no such class " + name;
        }
        if (resolved.rest().size() == 1 && !ScriptSources.hasMember(resolved.type(), resolved.rest().get(0), false)) {
            return "no member " + resolved.rest().get(0) + " on " + resolved.type().getName();
        }
        return null;
    }
}
