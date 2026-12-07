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
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AssignableTypeFilter;

import tv.phantombot.event.Event;

/**
 * Checks the hook names scripts use to bind to events. A script hook is named after the simple name of an event class, so moving an
 * event class keeps its hook while renaming it changes the hook
 *
 * @author mcawful
 */
class EventHookNamesTest {

    /**
     * The checked-in list of hook names, one per line
     */
    private static final String HOOKS_FILE = "/contract/event-hooks.txt";

    /**
     * A {@code $.bind} or {@code $api.on} call; the hook name is the string that follows
     */
    private static final Pattern BIND = Pattern.compile("(?:\\$\\.bind|\\$api\\.on)\\s*\\(\\s*(?:\\$script\\s*,\\s*)?(['\"])");

    /**
     * The hooks init.js handles itself, without an event class
     */
    private static final Pattern JS_ONLY_HOOKS = Pattern.compile("jsOnlyHooks\\s*=\\s*\\[([^\\]]*)\\]");

    /**
     * Returns every class below {@link Event}, as the bot finds them when it starts
     *
     * @return the event classes, by name
     */
    private static List<Class<?>> eventClasses() {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false) {
            @Override
            protected boolean isCandidateComponent(AnnotatedBeanDefinition beanDefinition) {
                return true;
            }
        };
        scanner.addIncludeFilter(new AssignableTypeFilter(Event.class));
        List<Class<?>> classes = new ArrayList<>();
        for (BeanDefinition definition : scanner.findCandidateComponents(Event.class.getPackageName())) {
            try {
                Class<?> type = Class.forName(definition.getBeanClassName(), false, EventHookNamesTest.class.getClassLoader());
                if (type != Event.class) {
                    classes.add(type);
                }
            } catch (ClassNotFoundException ex) {
                throw new IllegalStateException(ex);
            }
        }
        return classes;
    }

    /**
     * Turns an event class name or a name given to {@code $.bind} into a hook name, as {@code ScriptEventManager.formatEventName}
     * does
     *
     * @param name the name
     * @return the hook name
     */
    private static String hookName(String name) {
        return name.substring(0, 1).toLowerCase() + name.substring(1).replace("Event", "");
    }

    /**
     * Returns the hook of every event class that can be posted
     *
     * @return the hook names, each with the classes that give it
     */
    private static Map<String, List<String>> hooks() {
        Map<String, List<String>> hooks = new TreeMap<>();
        for (Class<?> type : eventClasses()) {
            if (!Modifier.isAbstract(type.getModifiers()) && !type.isInterface()) {
                hooks.computeIfAbsent(hookName(type.getSimpleName()), k -> new ArrayList<>()).add(type.getName());
            }
        }
        return hooks;
    }

    /**
     * The hooks of the event classes match the checked-in list
     *
     * @throws IOException if the list can not be read
     */
    @Test
    void hookNamesMatchTheCheckedInList() throws IOException {
        Set<String> expected;
        try (InputStream in = EventHookNamesTest.class.getResourceAsStream(HOOKS_FILE)) {
            expected = new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().map(String::trim)
                    .filter(line -> !line.isEmpty() && !line.startsWith("#")).collect(Collectors.toCollection(TreeSet::new));
        }
        assertEquals(String.join("\n", expected), String.join("\n", hooks().keySet()),
                "The script hook names changed; scripts and addons bound to a removed name stop receiving events");
    }

    /**
     * No two event classes give the same hook
     */
    @Test
    void eachHookComesFromOneClass() {
        Map<String, List<String>> shared = hooks().entrySet().stream().filter(e -> e.getValue().size() > 1)
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        assertTrue(shared.isEmpty(), "Event classes sharing a hook name: " + shared);
    }

    /**
     * An event class has {@code Event} at the end of its name and nowhere else after the first letter, since the hook name drops
     * every {@code Event} in it once the first letter is lowercase
     */
    @Test
    void eventClassNamesEndInEventOnly() {
        List<String> wrong = eventClasses().stream().map(Class::getSimpleName)
                .filter(name -> !name.endsWith("Event") || name.indexOf("Event", 1) != name.length() - 5).sorted().toList();
        assertTrue(wrong.isEmpty(), "Event class names without Event at the end, or with it also after the first letter: " + wrong);
    }

    /**
     * Every hook a shipped script binds to exists
     */
    @Test
    void scriptsBindOnlyToHooksThatExist() {
        Set<String> hooks = new TreeSet<>(hooks().keySet());
        Set<String> failures = new TreeSet<>();
        int binds = 0;
        List<ScriptSources.Script> scripts = ScriptSources.scripts();
        for (ScriptSources.Script script : scripts) {
            Matcher jsOnly = JS_ONLY_HOOKS.matcher(script.text());
            if (script.path().equals("javascript-source/init.js") && jsOnly.find()) {
                Arrays.stream(jsOnly.group(1).split(",")).map(s -> s.trim().replaceAll("^['\"]|['\"]$", ""))
                        .filter(s -> !s.isEmpty()).forEach(hooks::add);
            }
        }
        for (ScriptSources.Script script : scripts) {
            Matcher m = BIND.matcher(script.code());
            while (m.find()) {
                int end = script.text().indexOf(m.group(1), m.end());
                String name = script.text().substring(m.end(), end);
                binds++;
                if (!hooks.contains(hookName(name))) {
                    failures.add(script.at(m.start()) + " " + name);
                }
            }
        }
        assertTrue(binds > 100, "Expected more than 100 hook bindings in the scripts, found " + binds);
        assertTrue(failures.isEmpty(), "Scripts bind to hooks that do not exist:\n" + String.join("\n", failures));
    }
}
