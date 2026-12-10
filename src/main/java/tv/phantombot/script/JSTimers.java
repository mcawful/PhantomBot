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
package tv.phantombot.script;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import tv.phantombot.app.StopCoordinator;
import tv.phantombot.scheduling.ExecutorService;

import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 *
 * @author gmt2001
 */
@Component
// Created when first used; without @Lazy, Spring Boot creates a bean with @Scheduled methods at startup
@Lazy
public class JSTimers {

    private final Map<Integer, JSTimer> timers = new ConcurrentHashMap<>();
    private int index = 0;
    private boolean overflow = false;
    private volatile boolean stopped = false;

    /**
     * Constructor; registers the step that cancels the timers when the scripts are stopped, before the database closes
     *
     * @param stopCoordinator the {@link StopCoordinator}
     */
    JSTimers(StopCoordinator stopCoordinator) {
        stopCoordinator.register(StopCoordinator.Step.SCRIPTS, this::stop);
    }

    public int setTimeout(Runnable callback, int delayMS) {
        return this.setTimeout(callback, delayMS, null);
    }

    public int setTimeout(Runnable callback, int delayMS, String name) {
        int id = this.getNextId();
        delayMS = Math.max(1, delayMS);

        if (name == null || name.isBlank()) {
            name = "GenericTimeout" + id;
        }

        if (this.stopped) {
            return -1;
        }

        JSTimer timer = new JSTimer(name, false, callback);
        ScheduledFuture<?> future = ExecutorService.schedule(timer::run, delayMS, TimeUnit.MILLISECONDS);
        timer.setFuture(future);

        this.add(id, timer);

        return id;
    }

    public int setInterval(Runnable callback, int delayMS) {
        return this.setInterval(callback, delayMS, null);
    }

    public int setInterval(Runnable callback, int delayMS, String name) {
        int id = this.getNextId();
        delayMS = Math.max(1, delayMS);

        if (name == null || name.isBlank()) {
            name = "GenericInterval" + id;
        }

        if (this.stopped) {
            return -1;
        }

        JSTimer timer = new JSTimer(name, true, callback);
        ScheduledFuture<?> future = ExecutorService.scheduleAtFixedRate(timer::run, delayMS, delayMS, TimeUnit.MILLISECONDS);
        timer.setFuture(future);

        this.add(id, timer);

        return id;
    }

    /**
     * Keeps a timer; a timer added while {@link #stop()} runs is canceled here, since the loop there may not see it
     *
     * @param id the timer's id
     * @param timer the timer
     */
    private void add(int id, JSTimer timer) {
        this.timers.put(id, timer);

        if (this.stopped) {
            timer.cancel();
        }
    }

    /**
     * Cancels every timer and refuses new ones. A callback that is already running finishes
     */
    void stop() {
        tv.phantombot.console.debug.println("Kill script timers");
        this.stopped = true;
        this.timers.values().forEach(JSTimer::cancel);
        this.timers.clear();
    }

    public void clearTimer(int idx) {
        if (this.timers.containsKey(idx)) {
            JSTimer timer = this.timers.remove(idx);

            if (timer != null) {
                timer.cancel();
            }
        }
    }

    /**
     * Forgets the timers that have run or were canceled, every 15 minutes
     */
    @Scheduled(fixedRate = 15, initialDelay = 15, timeUnit = TimeUnit.MINUTES)
    private void cleanup() {
        this.timers.forEach((id, timer) -> {
            if (timer == null || timer.isCancelled()) {
                this.timers.remove(id);
            }
        });
    }

    private synchronized int getNextId() {
        if (this.index < Integer.MAX_VALUE && !this.overflow) {
            return this.index++;
        } else if (this.index < Integer.MAX_VALUE) {
            for (int b = this.index; b < Integer.MAX_VALUE; b++) {
                if (!this.timers.containsKey(b)) {
                    this.index = b;
                    return this.index++;
                }
            }
        }

        this.overflow = true;
        this.cleanup();

        for (int b = 0; b < Integer.MAX_VALUE; b++) {
            if (!this.timers.containsKey(b)) {
                this.index = b;
                return this.index++;
            }
        }

        throw new IllegalStateException("TimerQueue Exhausted");
    }

    private class JSTimer {

        private final String name;
        private final Runnable callback;
        private final boolean isInterval;
        private AtomicBoolean  isCancelled = new AtomicBoolean(false);
        private volatile ScheduledFuture<?> future = null;

        public JSTimer(String name, boolean isInterval, Runnable callback) {
            this.name = name + (isInterval ? " [interval]" : "");
            this.isInterval = isInterval;
            this.callback = callback;
        }

        public void setFuture(ScheduledFuture<?> future) {
            this.future = future;
        }

        public void cancel() {
            if (isCancelled.compareAndSet(false, true)) {
                ScheduledFuture<?> f = this.future;
                if (f != null) {
                    f.cancel(false);
                }
            }
        }

        public boolean isCancelled() {
            return this.isCancelled.get();
        }

        public void run() {
            try {
                if (this.isCancelled.get()) {
                    return;
                }

                tv.phantombot.script.RhinoRuntime.getContextFactory().enterContext();
                this.callback.run();
            } finally {
                org.mozilla.javascript.Context.exit();
                if (!this.isInterval) {
                    this.isCancelled.set(true);
                }
            }
        }

        @Override
        public int hashCode() {
            final int prime = 31;
            int result = 1;
            result = prime * result + getEnclosingInstance().hashCode();
            result = prime * result + Objects.hash(name, callback, isInterval);
            return result;
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj)
                return true;
            if (obj == null)
                return false;
            if (getClass() != obj.getClass())
                return false;
            JSTimer other = (JSTimer) obj;
            if (!getEnclosingInstance().equals(other.getEnclosingInstance()))
                return false;
            return Objects.equals(name, other.name) && Objects.equals(callback, other.callback)
                    && isInterval == other.isInterval;
        }

        private JSTimers getEnclosingInstance() {
            return JSTimers.this;
        }
    }
}
