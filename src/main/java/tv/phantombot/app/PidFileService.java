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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.function.Supplier;

import org.apache.commons.lang3.SystemUtils;
import org.springframework.stereotype.Component;

import tv.phantombot.app.StopCoordinator.Step;
import tv.phantombot.util.Reflect;

/**
 * Writes the bot's process id to {@code PhantomBot.<botname>.pid} in the bot folder on Linux, and deletes that file when
 * the bot stops
 * <p>
 * Nothing is written when the bot was started with {@code -Dinteractive}
 *
 * @author mcawful
 */
@Component
public final class PidFileService {

    private final StopCoordinator stopCoordinator;

    /**
     * Constructor
     *
     * @param stopCoordinator the {@link StopCoordinator}
     */
    PidFileService(StopCoordinator stopCoordinator) {
        this.stopCoordinator = stopCoordinator;
    }

    /**
     * Writes the PID file and registers the step that deletes it
     *
     * @param botName gives the bot name, which is part of the file name; only asked for on Linux
     */
    public void write(Supplier<String> botName) {
        if (!SystemUtils.IS_OS_LINUX || System.getProperty("interactive") != null) {
            return;
        }

        Path pidFile = Paths.get(Reflect.GetExecutionPath(), "PhantomBot." + botName.get() + ".pid");

        try {
            tv.phantombot.console.debug.println("Write PID");
            long pid = Reflect.pid();

            Files.write(pidFile, Long.toString(pid).getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
        } catch (IOException | NumberFormatException ex) {
            tv.phantombot.console.err.printStackTrace(ex);
        }

        this.stopCoordinator.register(Step.PID_FILE, () -> {
            try {
                tv.phantombot.console.debug.println("Delete PID");
                Files.deleteIfExists(pidFile);
            } catch (IOException ex) {
                tv.phantombot.console.err.printStackTrace(ex);
            }
        });
    }
}
