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
package tv.phantombot.console.commands;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AssignableTypeFilter;

/**
 * Checks {@link ConsoleCommandRegistry} and that the console commands match their {@code @consolecommand} documentation
 *
 * @author mcawful
 */
class ConsoleCommandRegistryTest {

    /**
     * The first word of a {@code @consolecommand} tag
     */
    private static final Pattern TAG = Pattern.compile("@consolecommand\\s+(\\S+)");

    /**
     * A command with the given names that does nothing
     *
     * @param names the names
     * @return the command
     */
    private static ConsoleCommand command(String... names) {
        return new ConsoleCommand() {
            @Override
            public List<String> names() {
                return List.of(names);
            }

            @Override
            public void run(String message, String arguments, String[] argument) {
            }
        };
    }

    /**
     * A name is found in any letter case; an unknown name finds nothing
     */
    @Test
    void findsByNameInAnyCase() {
        ConsoleCommand debug = command("debugon", "debugoff");
        ConsoleCommand exit = command("exit");
        ConsoleCommandRegistry registry = new ConsoleCommandRegistry(List.of(debug, exit));

        assertSame(debug, registry.find("debugon").orElseThrow());
        assertSame(debug, registry.find("DebugOff").orElseThrow());
        assertSame(exit, registry.find("EXIT").orElseThrow());
        assertTrue(registry.find("nosuchcommand").isEmpty());
        assertEquals(Set.of("debugon", "debugoff", "exit"), registry.names());
    }

    /**
     * Two commands with the same name, in any letter case, stop the registry from being built
     */
    @Test
    void refusesTwoCommandsWithOneName() {
        assertThrows(IllegalStateException.class, () -> new ConsoleCommandRegistry(List.of(command("exit"), command("Exit"))));
    }

    /**
     * The commands of the beans are exactly the commands documented with {@code @consolecommand} in the sources
     *
     * @throws Exception if the sources or the beans can not be read
     */
    @Test
    void beansMatchTheDocumentedCommands() throws Exception {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AssignableTypeFilter(ConsoleCommand.class));
        Set<String> registered = new TreeSet<>();
        for (BeanDefinition definition : scanner.findCandidateComponents(ConsoleCommand.class.getPackageName())) {
            @SuppressWarnings("unchecked")
            List<String> names = (List<String>) Class.forName(definition.getBeanClassName()).getDeclaredField("NAMES").get(null);
            for (String name : names) {
                assertEquals(name.toLowerCase(), name, definition.getBeanClassName());
                assertTrue(registered.add(name), "Two beans run " + name);
            }
        }

        Set<String> documented = new TreeSet<>();
        Path sources = Paths.get(System.getProperty("phantombot.project", ".")).resolve("src").resolve("main").resolve("java");
        try (Stream<Path> files = Files.walk(sources)) {
            for (Path file : (Iterable<Path>) files.filter(p -> p.toString().endsWith(".java"))::iterator) {
                Matcher m = TAG.matcher(Files.readString(file, StandardCharsets.UTF_8));
                while (m.find()) {
                    documented.add(m.group(1));
                }
            }
        } catch (IOException ex) {
            throw new IOException("Can not read " + sources, ex);
        }

        assertEquals(documented, registered);
    }
}
