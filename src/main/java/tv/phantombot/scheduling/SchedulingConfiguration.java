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

import java.util.concurrent.ScheduledExecutorService;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ConcurrentTaskScheduler;
import org.springframework.util.ReflectionUtils;

/**
 * The shared thread pool of {@link ExecutorService} as a bean, and the task scheduler over it, which runs the {@code @Scheduled} jobs
 * <p>
 * The pool exists before Spring starts and is still shut down by {@link tv.phantombot.PhantomBot#onExit()}, not by Spring, so neither
 * bean has a destroy method
 *
 * @author mcawful
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
public class SchedulingConfiguration {

    /**
     * The shared thread pool
     *
     * @return the pool of {@link ExecutorService}
     */
    @Bean(destroyMethod = "")
    public ScheduledExecutorService phantomBotExecutor() {
        return ExecutorService.executorService();
    }

    /**
     * The task scheduler, on the shared thread pool
     * <p>
     * It passes the exceptions of its tasks on to the pool, which prints them through {@link tv.phantombot.console.err}, so a repeating
     * task that throws stops, as with {@link ExecutorService#scheduleAtFixedRate(Runnable, long, long, java.util.concurrent.TimeUnit)}
     *
     * @param phantomBotExecutor the shared thread pool
     * @return the task scheduler
     */
    @Bean(destroyMethod = "")
    public ConcurrentTaskScheduler taskScheduler(ScheduledExecutorService phantomBotExecutor) {
        ConcurrentTaskScheduler taskScheduler = new ConcurrentTaskScheduler(phantomBotExecutor);
        taskScheduler.setErrorHandler(ReflectionUtils::rethrowRuntimeException);
        return taskScheduler;
    }
}
