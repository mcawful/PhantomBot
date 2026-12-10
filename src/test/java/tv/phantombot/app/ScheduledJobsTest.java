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

import tv.phantombot.discord.DiscordAPI;
import tv.phantombot.scheduling.ExecutorService;

/**
 * Checks that the {@link Scheduled} jobs of the bot's beans run on the shared thread pool, and that the beans are created at startup
 *
 * @author mcawful
 */
class ScheduledJobsTest {

    /**
     * A bean's job starts when the application context has started, runs on the pool's named threads, and closing the context leaves
     * the pool running
     *
     * @throws Exception if interrupted
     */
    @Test
    void runsTheJobsOnTheSharedPool() throws Exception {
        assertTrue(PhantomBotApplication.class.isAnnotationPresent(EnableScheduling.class));

        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            PhantomBotApplication.registerExecutor(context.getBeanFactory());
            context.register(SchedulingConfiguration.class, Job.class);
            context.refresh();
            assertTrue(Job.RUNS.await(10, TimeUnit.SECONDS));
            assertTrue(Job.threadName.startsWith("Phantombot-Executor-Thread-"), Job.threadName);
        }

        assertFalse(ExecutorService.executorService().isShutdown());
    }

    /**
     * Spring creates the bot's beans when the application context starts, so their jobs run from then on. Only {@link DiscordAPI} is
     * marked {@link Lazy}, and it has no job
     *
     * @throws Exception if a class can not be loaded
     */
    @Test
    void createsTheBeansWithJobsAtStartup() throws Exception {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(true);
        List<String> withJobs = new ArrayList<>();
        List<String> lazy = new ArrayList<>();

        for (BeanDefinition definition : scanner.findCandidateComponents("tv.phantombot")) {
            Class<?> type = Class.forName(definition.getBeanClassName(), false, ScheduledJobsTest.class.getClassLoader());
            if (type.isAnnotationPresent(Lazy.class)) {
                lazy.add(type.getName());
            }
            for (Method method : type.getDeclaredMethods()) {
                if (method.isAnnotationPresent(Scheduled.class)) {
                    withJobs.add(type.getName());
                    break;
                }
            }
        }

        assertEquals(4, withJobs.size(), withJobs.toString());
        assertEquals(List.of(DiscordAPI.class.getName()), lazy);
    }

    /**
     * Turns on {@link Scheduled}, as {@link PhantomBotApplication} does
     */
    @Configuration(proxyBeanMethods = false)
    @EnableScheduling
    static class SchedulingConfiguration {
    }

    /**
     * A bean with a job that runs every 50 ms
     */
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
