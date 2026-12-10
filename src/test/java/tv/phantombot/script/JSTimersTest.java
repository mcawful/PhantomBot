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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import tv.phantombot.app.StopCoordinator;
import tv.phantombot.app.StopCoordinator.Step;

/**
 * Checks that the script timers stop with the scripts, before the database closes
 *
 * @author mcawful
 */
class JSTimersTest {

    /**
     * Makes a {@link StopCoordinator}, whose constructor is package-private
     *
     * @return the coordinator
     * @throws Exception if it can not be made
     */
    static StopCoordinator stopCoordinator() throws Exception {
        Constructor<StopCoordinator> constructor = StopCoordinator.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        return constructor.newInstance();
    }

    /**
     * An interval and a timeout set by a script do not run once the scripts step has run, so nothing they do reaches the database
     * while it closes or after
     *
     * @throws Exception if interrupted
     */
    @Test
    void cancelsTheTimersBeforeTheDatabaseCloses() throws Exception {
        StopCoordinator stopCoordinator = stopCoordinator();
        JSTimers timers = new JSTimers(stopCoordinator);
        AtomicInteger intervalRuns = new AtomicInteger();
        AtomicInteger timeoutRuns = new AtomicInteger();
        AtomicInteger runsAfterClose = new AtomicInteger();
        CountDownLatch started = new CountDownLatch(2);
        AtomicBoolean closed = new AtomicBoolean();

        timers.setInterval(() -> {
            intervalRuns.incrementAndGet();
            started.countDown();
            if (closed.get()) {
                runsAfterClose.incrementAndGet();
            }
        }, 20, "made up interval");
        timers.setTimeout(() -> {
            timeoutRuns.incrementAndGet();
            if (closed.get()) {
                runsAfterClose.incrementAndGet();
            }
        }, 400, "made up timeout");
        stopCoordinator.register(Step.DATASTORE, () -> {
            closed.set(true);
            try {
                // Closing takes a moment; a timer still running would run here
                Thread.sleep(200);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        });

        assertTrue(started.await(10, TimeUnit.SECONDS));
        stopCoordinator.stopAll();
        int runs = intervalRuns.get();
        Thread.sleep(600);

        assertEquals(runs, intervalRuns.get(), "Interval runs after the scripts step");
        assertEquals(0, timeoutRuns.get(), "Timeout runs");
        assertEquals(0, runsAfterClose.get(), "Runs after the database closed");
    }

    /**
     * A timer asked for after the scripts step is refused with {@code -1}, and clearing it does nothing
     *
     * @throws Exception if interrupted
     */
    @Test
    void refusesNewTimersOnceStopped() throws Exception {
        StopCoordinator stopCoordinator = stopCoordinator();
        JSTimers timers = new JSTimers(stopCoordinator);
        AtomicInteger runs = new AtomicInteger();
        stopCoordinator.stopAll();

        assertEquals(-1, timers.setTimeout(runs::incrementAndGet, 1));
        assertEquals(-1, timers.setInterval(runs::incrementAndGet, 1));
        timers.clearTimer(-1);
        Thread.sleep(200);

        assertEquals(0, runs.get());
    }

    /**
     * A timer that is canceled before it runs does nothing when it is run, and does not leave a script context it never entered
     *
     * @throws Exception if the timer can not be made
     */
    @Test
    void canceledTimerRunsNothing() throws Exception {
        JSTimers timers = new JSTimers(stopCoordinator());
        AtomicInteger runs = new AtomicInteger();
        Class<?> timerClass = Class.forName(JSTimers.class.getName() + "$JSTimer");
        Constructor<?> constructor = timerClass.getDeclaredConstructor(JSTimers.class, String.class, boolean.class, Runnable.class);
        constructor.setAccessible(true);
        Object timer = constructor.newInstance(timers, "made up timeout", false, (Runnable) runs::incrementAndGet);
        Method cancel = timerClass.getDeclaredMethod("cancel");
        Method run = timerClass.getDeclaredMethod("run");
        cancel.setAccessible(true);
        run.setAccessible(true);

        cancel.invoke(timer);

        assertDoesNotThrow(() -> run.invoke(timer));
        assertEquals(0, runs.get());
    }
}
