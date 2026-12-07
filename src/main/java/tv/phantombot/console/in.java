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

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import tv.phantombot.PhantomBot;
import tv.phantombot.app.RuntimeFlags;

/**
 *
 * @author gmt2001
 */
public final class in {

    private static final BufferedReader br = new BufferedReader(new InputStreamReader(System.in));

    private in() {
    }

    /**
     * Reads a line from the console; with debug output on, the line is also written to the input log
     *
     * @return the line; {@code null} at the end of the input or on an error
     */
    public static String readLine() {
        return readLine(true);
    }

    /**
     * Reads a line from the console without writing it to the input log, for answers to prompts that may hold secrets
     *
     * @return the line; {@code null} at the end of the input or on an error
     */
    public static String readLineNotLogged() {
        return readLine(false);
    }

    private static String readLine(boolean log) {
        try {
            String s = br.readLine();

            if (log && RuntimeFlags.isDebugging()) {
                Logger.instance().log(Logger.LogType.Input, "[" + logTimestamp.log() + "] " + s);
                Logger.instance().log(Logger.LogType.Input, "");
            }

            return s;
        } catch (IOException ex) {
            tv.phantombot.console.err.printStackTrace(ex);
        }

        return null;
    }
}
