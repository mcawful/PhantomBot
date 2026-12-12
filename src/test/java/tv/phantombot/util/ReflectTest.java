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

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Checks the jar directory lookup that every static file request uses, and the thread dump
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

    /**
     * The thread dump is text and lists virtual threads, which run the web requests' blocking work
     *
     * @param dir a temporary folder for the dump
     * @throws Exception if the dump can not be written
     */
    @Test
    void dumpsVirtualThreadsAsText(@TempDir Path dir) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        Thread waiting = Thread.ofVirtual().name("reflect-test-virtual").start(() -> {
            try {
                done.await();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        });

        try {
            Path file = dir.resolve("threads.txt");
            Reflect.dumpThreads(file.toString());

            String dump = Files.readString(file, StandardCharsets.UTF_8);
            assertTrue(dump.contains("\"reflect-test-virtual\" virtual"), dump);
        } finally {
            done.countDown();
            waiting.join();
        }
    }
}
