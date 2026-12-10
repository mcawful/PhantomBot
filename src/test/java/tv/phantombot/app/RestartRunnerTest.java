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
package tv.phantombot.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * Checks the command the restart runner starts for each system
 *
 * @author mcawful
 */
class RestartRunnerTest {

    /**
     * On Linux and macOS the whole restart command is the argument of {@code -c}, so every word of it runs
     */
    @Test
    void passesTheWholeCommandToTheShell() {
        assertEquals(List.of("/bin/bash", "-c", "systemctl restart phantombot"),
                RestartRunner.command("Linux", "systemctl restart phantombot"));
        assertEquals(List.of("/bin/sh", "-c", "launchctl kickstart -k gui/501/phantombot"),
                RestartRunner.command("Mac OS X", "launchctl kickstart -k gui/501/phantombot"));
        assertEquals(List.of("/bin/sh", "-c", "service phantombot restart"),
                RestartRunner.command("FreeBSD", "service phantombot restart"));
    }

    /**
     * On Windows the words go to {@code cmd.exe /c} one by one, as they always have
     */
    @Test
    void passesTheWordsToCmdOnWindows() {
        assertEquals(List.of("cmd.exe", "/c", "C:\\PhantomBot\\restart.bat", "now"),
                RestartRunner.command("Windows 11", "C:\\PhantomBot\\restart.bat now"));
    }

    /**
     * A system with no known shell gets no command
     */
    @Test
    void refusesAnUnknownSystem() {
        assertNull(RestartRunner.command("Made Up OS", "restart"));
    }
}
