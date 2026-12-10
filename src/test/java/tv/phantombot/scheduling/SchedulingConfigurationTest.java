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
package tv.phantombot.scheduling;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.scheduling.TaskScheduler;

/**
 * Checks that the shared thread pool is a bean, that the task scheduler runs on it, and that closing the application context leaves the
 * pool running
 *
 * @author mcawful
 */
class SchedulingConfigurationTest {

    /**
     * The pool bean is the pool of {@link ExecutorService}, the task scheduler runs its tasks on that pool's named threads, and the pool
     * is still running after the context closed
     *
     * @throws Exception if the task does not run
     */
    @Test
    void usesTheSharedPool() throws Exception {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(SchedulingConfiguration.class)) {
            assertSame(ExecutorService.executorService(), context.getBean("phantomBotExecutor"));
            TaskScheduler taskScheduler = context.getBean("taskScheduler", TaskScheduler.class);

            String[] threadName = new String[1];
            taskScheduler.schedule(() -> threadName[0] = Thread.currentThread().getName(), Instant.now()).get(10, TimeUnit.SECONDS);
            assertTrue(threadName[0].startsWith("Phantombot-Executor-Thread-"), threadName[0]);
        }

        assertFalse(ExecutorService.executorService().isShutdown());
    }

    /**
     * A repeating task given to the task scheduler stops when it throws, as on the pool itself
     *
     * @throws Exception if interrupted
     */
    @Test
    void stopsARepeatingTaskThatThrew() throws Exception {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(SchedulingConfiguration.class)) {
            TaskScheduler taskScheduler = context.getBean(TaskScheduler.class);

            AtomicInteger runs = new AtomicInteger();
            ScheduledFuture<?> future = taskScheduler.scheduleAtFixedRate(() -> {
                runs.incrementAndGet();
                throw new IllegalStateException("Made-up failure");
            }, Duration.ofMillis(20));
            Thread.sleep(500);

            assertTrue(future.isDone());
            assertEquals(1, runs.get());
        }
    }
}
