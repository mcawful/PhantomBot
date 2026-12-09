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
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

/**
 * Lists every {@code instance()} call and every deprecated Java class or member the scripts reach, and compares the list
 * with {@code contract/script-legacy-refs.txt}, so that no script starts to use one again while the bridges are removed
 *
 * @author mcawful
 */
class ScriptLegacyReferencesTest {

    /**
     * The list of the references that are still allowed
     */
    private static final String LIST_FILE = "/contract/script-legacy-refs.txt";

    /**
     * A call to {@code instance()} on a class name or a local name for one
     */
    private static final Pattern INSTANCE = Pattern.compile("(?<![\\w$.])(?:[A-Za-z_$][\\w$]*\\s*\\.\\s*)*([A-Za-z_$][\\w$]*)\\s*\\.\\s*instance\\s*\\(");

    /**
     * Finds the references in the scripts
     *
     * @return {@code path target} mapped to how often it occurs
     */
    private static Map<String, Integer> found() {
        Map<String, Integer> found = new TreeMap<>();
        Map<String, Class<?>> globals = new TreeMap<>();
        ScriptGlobalsTest.OBJECTS.forEach((name, type) -> globals.put("$." + name, type));
        globals.putAll(ScriptGlobalsTest.SCOPE_OBJECTS);
        Pattern read = Pattern.compile("(?<![\\w$.])(" + String.join("|", globals.keySet().stream().map(Pattern::quote).toList())
                + ")\\s*\\.\\s*([A-Za-z_$][\\w$]*)(?![\\w$])");
        for (ScriptSources.Script script : ScriptSources.scripts()) {
            Matcher m = INSTANCE.matcher(script.code());
            while (m.find()) {
                found.merge(script.path() + " " + m.group(1) + ".instance()", 1, Integer::sum);
            }
            m = ScriptJavaReferencesTest.REFERENCE.matcher(script.code());
            while (m.find()) {
                List<String> chain = Arrays.stream(m.group(2).split("\\.")).map(String::trim).toList();
                if (m.group(1) == null && !ScriptJavaReferencesTest.BARE_PACKAGES.contains(chain.get(0))) {
                    continue;
                }
                ScriptJavaReferencesTest.Resolved resolved = ScriptJavaReferencesTest.resolve(chain);
                String target = resolved == null ? null : deprecated(resolved.type(), resolved.rest().isEmpty() ? null : resolved.rest().get(0));
                if (target != null) {
                    found.merge(script.path() + " " + target, 1, Integer::sum);
                }
            }
            m = read.matcher(script.code());
            while (m.find()) {
                Class<?> type = globals.get(m.group(1));
                if (deprecated(type, m.group(2)) != null) {
                    found.merge(script.path() + " " + m.group(1) + "." + m.group(2), 1, Integer::sum);
                }
            }
        }
        return found;
    }

    /**
     * Tells if a class, or a member of it, is deprecated; {@code instance} is left to the {@link #INSTANCE} check
     *
     * @param type the class
     * @param member the member name, or {@code null} for the class itself
     * @return the class name, with the member if it is the member that is deprecated; {@code null} if neither is
     */
    private static String deprecated(Class<?> type, String member) {
        if (isDeprecated(type)) {
            return type.getName() + (member == null ? "" : "." + member);
        }
        if (member == null || member.equals("instance")) {
            return null;
        }
        List<AnnotatedElement> members = Arrays.stream(type.getMethods()).filter(method -> method.getName().equals(member))
                .map(AnnotatedElement.class::cast).collect(Collectors.toList());
        Arrays.stream(type.getFields()).filter(field -> field.getName().equals(member)).forEach(members::add);
        return !members.isEmpty() && members.stream().allMatch(ScriptLegacyReferencesTest::isDeprecated) ? type.getName() + "." + member : null;
    }

    /**
     * Tells if a class, method or field carries {@link Deprecated}
     *
     * @param element the class, method or field
     * @return {@code true} if deprecated
     */
    private static boolean isDeprecated(AnnotatedElement element) {
        return element.isAnnotationPresent(Deprecated.class)
                || (element instanceof Method method && method.getDeclaringClass().isAnnotationPresent(Deprecated.class))
                || (element instanceof Field field && field.getDeclaringClass().isAnnotationPresent(Deprecated.class));
    }

    /**
     * Reads the allowed list
     *
     * @return {@code path target} mapped to the allowed count
     * @throws IOException if the list can not be read
     */
    private static Map<String, Integer> allowed() throws IOException {
        Map<String, Integer> allowed = new TreeMap<>();
        try (InputStream in = Objects.requireNonNull(ScriptLegacyReferencesTest.class.getResourceAsStream(LIST_FILE), LIST_FILE);
                BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            reader.lines().map(String::trim).filter(line -> !line.isEmpty() && !line.startsWith("#")).forEach(line -> {
                int space = line.lastIndexOf(' ');
                allowed.put(line.substring(0, space), Integer.valueOf(line.substring(space + 1)));
            });
        }
        return allowed;
    }

    /**
     * The scripts use exactly the {@code instance()} calls and deprecated Java targets in the list. A new use fails; a use that
     * is gone must be taken off the list, so the list only shrinks
     *
     * @throws IOException if the list can not be read
     */
    @Test
    void scriptsUseOnlyTheListedLegacyReferences() throws IOException {
        Map<String, Integer> found = found();
        String actual = found.entrySet().stream().map(e -> e.getKey() + " " + e.getValue()).collect(Collectors.joining("\n"));
        String expected = allowed().entrySet().stream().map(e -> e.getKey() + " " + e.getValue()).collect(Collectors.joining("\n"));
        assertEquals(expected, actual, "The scripts' instance() calls and deprecated Java targets differ from " + LIST_FILE
                + ". Do not add a new one; when one is gone, take it off the list");
    }
}
