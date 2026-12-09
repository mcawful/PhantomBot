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
package tv.phantombot.util;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

/**
 * Checks the jar directory lookup that every static file request uses
 *
 * @author mcawful
 */
class ReflectTest {

    /**
     * The directory is found once and the same value is returned afterwards, so a request does not look it up again
     */
    @Test
    void keepsTheExecutionPath() {
        String first = Reflect.GetExecutionPath();

        assertTrue(Files.isDirectory(Path.of(first)), first);
        assertSame(first, Reflect.GetExecutionPath());
    }
}
