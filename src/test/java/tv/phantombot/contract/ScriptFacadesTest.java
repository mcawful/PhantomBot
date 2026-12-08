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

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import tv.phantombot.web.overlay.WsAlertsPollsHandler;
import tv.phantombot.web.panel.WsPanelHandler;
import tv.phantombot.web.ytplayer.WsYTHandler;

/**
 * Checks that the web socket handlers scripts reach as {@code $.panelsocketserver}, {@code $.alertspollssocket} and {@code $.ytplayer}
 * keep every public method and field they had, with the same parameter and return types, so the code behind them can move
 *
 * @author mcawful
 */
class ScriptFacadesTest {

    /**
     * The checked-in list of public members, one per line
     */
    private static final String FACADES_FILE = "/contract/script-facades.txt";

    /**
     * The handlers scripts reach through a global
     */
    private static final List<Class<?>> FACADES = List.of(WsPanelHandler.class, WsAlertsPollsHandler.class, WsYTHandler.class);

    /**
     * Returns the public methods and fields of a class, without those of {@link Object}, one line each
     *
     * @param type the class
     * @return the members
     */
    private static Set<String> members(Class<?> type) {
        Set<String> members = new TreeSet<>();
        for (Method method : type.getMethods()) {
            if (method.getDeclaringClass() != Object.class) {
                members.add(type.getName() + " " + (Modifier.isStatic(method.getModifiers()) ? "static " : "") + method.getName() + "("
                        + Arrays.stream(method.getParameterTypes()).map(Class::getTypeName).collect(Collectors.joining(",")) + ") "
                        + method.getReturnType().getTypeName());
            }
        }
        for (Field field : type.getFields()) {
            members.add(type.getName() + " " + (Modifier.isStatic(field.getModifiers()) ? "static " : "") + "field " + field.getName() + " "
                    + field.getType().getTypeName());
        }
        return members;
    }

    /**
     * Every member in the checked-in list still exists
     *
     * @throws IOException if the list can not be read
     */
    @Test
    void handlersKeepTheirPublicMembers() throws IOException {
        Set<String> expected;
        try (InputStream in = ScriptFacadesTest.class.getResourceAsStream(FACADES_FILE)) {
            expected = new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().map(String::trim)
                    .filter(line -> !line.isEmpty() && !line.startsWith("#")).collect(Collectors.toCollection(TreeSet::new));
        }
        Set<String> actual = new TreeSet<>();
        FACADES.forEach(type -> actual.addAll(members(type)));
        Set<String> missing = new TreeSet<>(expected);
        missing.removeAll(actual);
        assertTrue(expected.size() > 50 && missing.isEmpty(), "Members scripts and addons may call are gone or changed:\n" + String.join("\n", missing)
                + "\n\nThe handlers now have:\n" + String.join("\n", actual));
    }
}
