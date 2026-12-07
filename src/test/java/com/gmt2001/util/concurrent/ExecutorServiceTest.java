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
package com.gmt2001.util.concurrent;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.concurrent.FutureTask;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

/**
 * Checks which ended pool tasks {@link ExecutorService} reports as failed
 *
 * @author mcawful
 */
class ExecutorServiceTest {

    /**
     * A task that threw is reported with its exception
     */
    @Test
    void reportsATaskThatThrew() {
        IllegalStateException thrown = new IllegalStateException("made up");
        FutureTask<Void> task = new FutureTask<>(() -> {
            throw thrown;
        });
        task.run();
        assertSame(thrown, ExecutorService.failureOf(task, null));
    }

    /**
     * A task that ended normally, a cancelled task and a task that has not run are not reported
     */
    @Test
    void ignoresOtherTasks() {
        FutureTask<Void> finished = new FutureTask<>(() -> null);
        finished.run();
        assertNull(ExecutorService.failureOf(finished, null));

        FutureTask<Void> cancelled = new FutureTask<>(() -> null);
        cancelled.cancel(false);
        assertNull(ExecutorService.failureOf(cancelled, null));

        assertNull(ExecutorService.failureOf(new FutureTask<>(() -> null), null));
        assertNull(ExecutorService.failureOf(() -> { }, null));
    }

    /**
     * An exception thrown out of a task that is not a future is reported as it is
     */
    @Test
    void reportsAnExceptionThrownOutOfTheTask() {
        RuntimeException thrown = new RuntimeException("made up");
        assertSame(thrown, ExecutorService.failureOf(() -> { }, thrown));
    }

    /**
     * A repeating task that throws on the pool is stopped, and its exception is reported
     *
     * @throws Exception if the task does not run
     */
    @Test
    void reportsARepeatingTaskThatThrew() throws Exception {
        IllegalStateException thrown = new IllegalStateException("made up");
        ScheduledFuture<?> future = ExecutorService.scheduleAtFixedRate(() -> {
            throw thrown;
        }, 0, 1, TimeUnit.HOURS);

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!future.isDone() && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }

        assertSame(thrown, ExecutorService.failureOf((Runnable) future, null));
    }
}
