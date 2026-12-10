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
package tv.phantombot.twitch.helix;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ScheduledThreadPoolExecutor;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.concurrent.ConcurrentTaskScheduler;

import reactor.core.publisher.Mono;
import tv.phantombot.app.StopCoordinator;
import tv.phantombot.app.StopCoordinator.Step;

/**
 * Checks that the Helix request queue sends what is still queued when the bot stops, after the scripts are stopped
 *
 * @author mcawful
 */
class HelixQueueTest {

    private final ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1);

    /**
     * Shuts down the test's scheduler
     */
    @AfterEach
    void shutDown() {
        this.executor.shutdownNow();
    }

    /**
     * A request queued before the stop and one queued at the scripts step are both sent before the database closes, and the queue
     * is no longer scheduled afterwards
     *
     * @throws Exception if the queue can not be reached
     */
    @Test
    void sendsTheQueuedRequestsAfterTheScriptsStep() throws Exception {
        this.executor.setRemoveOnCancelPolicy(true);
        StopCoordinator stopCoordinator = stopCoordinator();
        Helix helix = helix(stopCoordinator);
        helix.startQueue();
        assertEquals(1, this.executor.getQueue().size(), "Scheduled queue runs");

        Queue<Mono<JSONObject>> queue = requestQueue(helix);
        List<String> sent = Collections.synchronizedList(new ArrayList<>());
        List<String> order = new ArrayList<>();
        queue.add(request(sent, "before the stop"));
        stopCoordinator.register(Step.SCRIPTS, () -> {
            order.add("scripts");
            queue.add(request(sent, "from a shutdown handler"));
        });
        stopCoordinator.register(Step.DATASTORE, () -> order.add("database closed after " + sent.size() + " requests"));

        stopCoordinator.stopAll();

        assertEquals(List.of("before the stop", "from a shutdown handler"), sent);
        assertEquals(List.of("scripts", "database closed after 2 requests"), order);
        assertTrue(queue.isEmpty());
        assertTrue(this.executor.getQueue().isEmpty(), "The queue is still scheduled");
    }

    /**
     * Makes a {@link StopCoordinator}, whose constructor is package-private
     *
     * @return the coordinator
     * @throws Exception if it can not be made
     */
    private static StopCoordinator stopCoordinator() throws Exception {
        Constructor<StopCoordinator> constructor = StopCoordinator.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        return constructor.newInstance();
    }

    /**
     * Makes a {@link Helix} on the test's scheduler; the other parts are not used by the queue
     *
     * @param stopCoordinator the coordinator
     * @return the client
     * @throws Exception if it can not be made
     */
    private Helix helix(StopCoordinator stopCoordinator) throws Exception {
        Constructor<?> constructor = Helix.class.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        return (Helix) constructor.newInstance(null, null, null, null, null, null, new ConcurrentTaskScheduler(this.executor),
                stopCoordinator);
    }

    /**
     * The client's request queue
     *
     * @param helix the client
     * @return the queue
     * @throws Exception if it can not be reached
     */
    @SuppressWarnings("unchecked")
    private static Queue<Mono<JSONObject>> requestQueue(Helix helix) throws Exception {
        Field field = Helix.class.getDeclaredField("requestQueue");
        field.setAccessible(true);
        return (Queue<Mono<JSONObject>>) field.get(helix);
    }

    /**
     * A queued request that records its name when it is sent
     *
     * @param sent the names of the requests sent
     * @param name this request's name
     * @return the request
     */
    private static Mono<JSONObject> request(List<String> sent, String name) {
        return Mono.fromSupplier(() -> {
            sent.add(name);
            return new JSONObject();
        }).cache();
    }
}
