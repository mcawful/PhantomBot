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
package tv.phantombot.console;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import tv.phantombot.app.RuntimeFlags;
import tv.phantombot.config.CaselessProperties;

/**
 * Checks that debug lines printed on the console are filtered as they are in the debug log
 *
 * @author mcawful
 */
class DebugOutputTest {

    private static final String SECRET = "madeupwebauthtoken";

    private PrintStream oldOut;
    private ByteArrayOutputStream captured;

    /**
     * Turns debug output on and captures the console
     */
    @BeforeEach
    void captureConsole() {
        CaselessProperties.instance().setProperty("webauth", SECRET);
        RuntimeFlags.setDebugging(true);
        this.oldOut = System.out;
        this.captured = new ByteArrayOutputStream();
        System.setOut(new PrintStream(this.captured, true, StandardCharsets.UTF_8));
    }

    /**
     * Puts the console back and turns debug output off
     */
    @AfterEach
    void restoreConsole() {
        System.setOut(this.oldOut);
        RuntimeFlags.setDebugging(false);
        CaselessProperties.instance().remove("webauth");
    }

    /**
     * A secret value in a debug line is hidden on the console
     */
    @Test
    void hidesSecretValues() {
        debug.println("token " + SECRET);
        debug.printlnRhino("[init.js] token " + SECRET);

        String console = this.captured.toString(StandardCharsets.UTF_8);
        assertFalse(console.contains(SECRET), console);
        assertTrue(console.contains("token ***"), console);
    }

    /**
     * A line given with a description prints the description on the console, not the text
     */
    @Test
    void printsTheDescription() {
        debug.println("New oauth=madeupnewtoken refresh=madeuprefresh", "Got new oauth");

        String console = this.captured.toString(StandardCharsets.UTF_8);
        assertFalse(console.contains("madeupnewtoken"), console);
        assertTrue(console.contains("Got new oauth"), console);
    }

    /**
     * With debug output off, a debug line is not turned into text or filtered, so requests that log one pay nothing for it
     */
    @Test
    void doesNothingWhenOff() {
        RuntimeFlags.setDebugging(false);
        int[] calls = {0};
        Object line = new Object() {
            @Override
            public String toString() {
                calls[0]++;
                return "token " + SECRET;
            }
        };

        debug.println(line);
        debug.println(line, false);

        assertEquals(0, calls[0], "toString calls");
        assertEquals("", this.captured.toString(StandardCharsets.UTF_8));

        debug.println(line, true);
        assertEquals(1, calls[0], "toString calls when forced");
        assertTrue(this.captured.toString(StandardCharsets.UTF_8).contains("token ***"));
    }
}
