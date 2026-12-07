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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import tv.phantombot.scheduling.ExecutorService;

/**
 * Checks that the {@link Scheduled} jobs of the bot's lazy beans run on the shared thread pool
 *
 * @author mcawful
 */
class ScheduledJobsTest {

    /**
     * A lazy bean's job starts when the bean is created, runs on the pool's named threads, and closing the context leaves the pool
     * running
     *
     * @throws Exception if interrupted
     */
    @Test
    void runsTheJobsOfLazyBeansOnTheSharedPool() throws Exception {
        assertTrue(PhantomBotApplication.class.isAnnotationPresent(EnableScheduling.class));

        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            PhantomBotApplication.registerExecutor(context.getBeanFactory());
            context.register(SchedulingConfiguration.class, Job.class);
            context.refresh();
            Thread.sleep(200);
            // Not created yet, so not scheduled
            assertEquals(2, Job.RUNS.getCount());

            context.getBean(Job.class);
            assertTrue(Job.RUNS.await(10, TimeUnit.SECONDS));
            assertTrue(Job.threadName.startsWith("Phantombot-Executor-Thread-"), Job.threadName);
        }

        assertFalse(ExecutorService.executorService().isShutdown());
    }

    /**
     * Every bean of the bot with a {@link Scheduled} method is marked {@link Lazy}. Spring Boot's lazy initialization leaves out
     * beans with such methods, so without it they would be created, and start their work, when the application context starts
     *
     * @throws Exception if a class can not be loaded
     */
    @Test
    void marksEveryBeanWithJobsLazy() throws Exception {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(true);
        List<String> withJobs = new ArrayList<>();
        List<String> notLazy = new ArrayList<>();

        for (BeanDefinition definition : scanner.findCandidateComponents("tv.phantombot")) {
            Class<?> type = Class.forName(definition.getBeanClassName(), false, ScheduledJobsTest.class.getClassLoader());
            for (Method method : type.getDeclaredMethods()) {
                if (method.isAnnotationPresent(Scheduled.class)) {
                    withJobs.add(type.getName());
                    if (!type.isAnnotationPresent(Lazy.class)) {
                        notLazy.add(type.getName());
                    }
                    break;
                }
            }
        }

        assertEquals(5, withJobs.size(), withJobs.toString());
        assertTrue(notLazy.isEmpty(), notLazy.toString());
    }

    /**
     * Turns on {@link Scheduled}, as {@link PhantomBotApplication} does
     */
    @Configuration(proxyBeanMethods = false)
    @EnableScheduling
    static class SchedulingConfiguration {
    }

    /**
     * A lazy bean with a job that runs every 50 ms
     */
    @Lazy
    static class Job {

        static final CountDownLatch RUNS = new CountDownLatch(2);
        static volatile String threadName = "";

        @Scheduled(fixedRate = 50)
        private void run() {
            threadName = Thread.currentThread().getName();
            RUNS.countDown();
        }
    }
}
