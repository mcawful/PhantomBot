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

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import tv.phantombot.PhantomBot;
import tv.phantombot.app.StopCoordinator.Step;

/**
 * Checks the order in which {@link StopCoordinator} runs the stop steps
 *
 * @author mcawful
 */
class StopCoordinatorTest {

    /**
     * Steps run in the order of {@link Step}, whatever order they were registered in, and the actions of one step run in the
     * order they were registered
     */
    @Test
    void runsTheStepsInOrder() {
        StopCoordinator stopCoordinator = new StopCoordinator();
        List<String> ran = new ArrayList<>();
        stopCoordinator.register(Step.EXECUTOR, () -> ran.add("executor"));
        stopCoordinator.register(Step.DATASTORE, () -> ran.add("datastore"));
        stopCoordinator.register(Step.FILE_WATCHER, () -> ran.add("file watcher"));
        stopCoordinator.register(Step.DATASTORE, () -> ran.add("datastore 2"));
        stopCoordinator.register(Step.CHAT, () -> ran.add("chat"));

        stopCoordinator.stopAll();

        assertEquals(List.of("file watcher", "chat", "datastore", "datastore 2", "executor"), ran);
    }

    /**
     * An action that throws does not keep the later ones from running
     */
    @Test
    void keepsGoingAfterAFailure() {
        StopCoordinator stopCoordinator = new StopCoordinator();
        List<String> ran = new ArrayList<>();
        stopCoordinator.register(Step.WEB_SERVER, () -> {
            throw new IllegalStateException("made up");
        });
        stopCoordinator.register(Step.DATASTORE, () -> ran.add("datastore"));
        stopCoordinator.register(Step.BOTLOGIN, () -> ran.add("botlogin"));

        stopCoordinator.stopAll();

        assertEquals(List.of("datastore", "botlogin"), ran);
    }

    /**
     * The steps run only once, and an action registered for a step that has already run is ignored, while one registered for a
     * later step still runs
     */
    @Test
    void runsOnceAndIgnoresLateActions() {
        StopCoordinator stopCoordinator = new StopCoordinator();
        List<String> ran = new ArrayList<>();
        stopCoordinator.register(Step.SCRIPTS, () -> {
            ran.add("scripts");
            stopCoordinator.register(Step.CHAT, () -> ran.add("late chat"));
            stopCoordinator.register(Step.SCRIPTS, () -> ran.add("late scripts"));
            stopCoordinator.register(Step.EXECUTOR, () -> ran.add("executor"));
        });

        stopCoordinator.stopAll();
        stopCoordinator.stopAll();
        stopCoordinator.register(Step.EXECUTOR, () -> ran.add("after"));
        stopCoordinator.stopAll();

        assertEquals(List.of("scripts", "executor"), ran);
    }
}
