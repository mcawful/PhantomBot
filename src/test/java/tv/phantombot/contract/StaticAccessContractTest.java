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

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * Lists every static {@code instance()} call, every {@code PhantomBotApplication.getBean} call and every
 * {@code Datastore2.current()} call in the Java code, and compares the list with {@code contract/static-access.txt}, so that no
 * class starts to reach a bean through a static again
 *
 * @author mcawful
 */
class StaticAccessContractTest {

    /**
     * The list of the calls that are still allowed
     */
    private static final String LIST_FILE = "/contract/static-access.txt";

    /**
     * A static call on a class name, possibly written with its package: {@code X.instance(...)}, {@code X.getBean(...)},
     * {@code X.getBeanIfCreated(...)} or {@code X.current(...)}, or a method reference to one of them such as
     * {@code X::instance}
     */
    private static final Pattern CALL = Pattern.compile("(?<![\\w$.])(?:[a-z_$][\\w$]*\\s*\\.\\s*)*([A-Z][\\w$]*)\\s*"
            + "(?:\\.\\s*(instance|getBean|getBeanIfCreated|current)\\s*\\(|::\\s*(instance|getBean|getBeanIfCreated|current)\\b)");

    /**
     * Removes the comments, string literals and character literals from Java code, keeping the line breaks
     *
     * @param code the code
     * @return the code without them
     */
    static String stripCommentsAndStrings(String code) {
        StringBuilder out = new StringBuilder(code.length());
        int i = 0;
        while (i < code.length()) {
            char c = code.charAt(i);
            if (code.startsWith("//", i)) {
                while (i < code.length() && code.charAt(i) != '\n') {
                    i++;
                }
            } else if (code.startsWith("/*", i)) {
                int end = code.indexOf("*/", i + 2);
                end = end < 0 ? code.length() : end + 2;
                code.substring(i, end).chars().filter(ch -> ch == '\n').forEach(ch -> out.append('\n'));
                i = end;
            } else if (code.startsWith("\"\"\"", i)) {
                int end = code.indexOf("\"\"\"", i + 3);
                end = end < 0 ? code.length() : end + 3;
                code.substring(i, end).chars().filter(ch -> ch == '\n').forEach(ch -> out.append('\n'));
                out.append("\"\"");
                i = end;
            } else if (c == '"' || c == '\'') {
                i++;
                while (i < code.length() && code.charAt(i) != c) {
                    i += code.charAt(i) == '\\' ? 2 : 1;
                }
                i++;
                out.append(c).append(c);
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString();
    }

    /**
     * Finds the calls in {@code src/main/java}
     *
     * @return {@code path Class.method()} mapped to how often it occurs
     */
    private static Map<String, Integer> found() {
        Path root = ScriptSources.PROJECT.resolve(Path.of("src", "main", "java"));
        Map<String, Integer> found = new TreeMap<>();
        try (Stream<Path> files = Files.walk(root)) {
            files.filter(file -> file.toString().endsWith(".java")).forEach(file -> {
                String path = root.relativize(file).toString().replace('\\', '/');
                String code;
                try {
                    code = stripCommentsAndStrings(Files.readString(file, StandardCharsets.UTF_8));
                } catch (IOException ex) {
                    throw new UncheckedIOException(ex);
                }
                Matcher m = CALL.matcher(code);
                while (m.find()) {
                    String type = m.group(1);
                    String method = m.group(2) != null ? m.group(2) : m.group(3);
                    if (method.startsWith("getBean") ? !type.equals("PhantomBotApplication") : method.equals("current") && !type.equals("Datastore2")) {
                        continue;
                    }
                    found.merge(path + " " + type + "." + method + "()", 1, Integer::sum);
                }
            });
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        return found;
    }

    /**
     * Reads the allowed list
     *
     * @return {@code path Class.method()} mapped to the allowed count
     * @throws IOException if the list can not be read
     */
    private static Map<String, Integer> allowed() throws IOException {
        Map<String, Integer> allowed = new TreeMap<>();
        try (InputStream in = Objects.requireNonNull(StaticAccessContractTest.class.getResourceAsStream(LIST_FILE), LIST_FILE);
                BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            reader.lines().map(String::trim).filter(line -> !line.isEmpty() && !line.startsWith("#")).forEach(line -> {
                int space = line.lastIndexOf(' ');
                allowed.put(line.substring(0, space), Integer.valueOf(line.substring(space + 1)));
            });
        }
        return allowed;
    }

    /**
     * The Java code makes exactly the static calls in the list. A new call fails; a call that is gone must be taken off the
     * list, so the list only shrinks
     *
     * @throws IOException if the list can not be read
     */
    @Test
    void javaMakesOnlyTheListedStaticCalls() throws IOException {
        String actual = found().entrySet().stream().map(e -> e.getKey() + " " + e.getValue()).collect(Collectors.joining("\n"));
        String expected = allowed().entrySet().stream().map(e -> e.getKey() + " " + e.getValue()).collect(Collectors.joining("\n"));
        assertEquals(expected, actual, "The Java code's static instance(), getBean and Datastore2.current() calls differ from "
                + LIST_FILE + ". Inject the bean instead of adding a call; when a call is gone, take it off the list");
    }
}
