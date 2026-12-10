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

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;
import tv.phantombot.PhantomBot;

/**
 * Runs the steps that stop the bot, in a fixed order
 * <p>
 * Each component registers the step that stops it, when it is created or when it starts, so a part that never started is not
 * stopped. {@link PhantomBot#onExit()} runs the steps once, in the order of {@link Step}. Each step runs on its own, so one
 * that fails does not keep the later ones, such as closing the database, from running
 * <p>
 * The steps are a fixed list rather than {@code Phased} beans, so the printed shutdown order stays the same whichever bean
 * Spring creates first
 *
 * @author mcawful
 */
@Component
public final class StopCoordinator {

    /**
     * The steps, in the order they run
     */
    public enum Step {
        /**
         * Stop making the class data sharing archive
         */
        CLASS_DATA_ARCHIVE,
        /**
         * Stop watching the script files for changes
         */
        FILE_WATCHER,
        /**
         * Stop sending events to the scripts
         */
        SCRIPT_EVENTS,
        /**
         * Disconnect from chat
         */
        CHAT,
        /**
         * Disconnect from EventSub
         */
        EVENTSUB,
        /**
         * Stop the Twitch status cache
         */
        TWITCH_CACHE,
        /**
         * Stop the Twitch Team cache
         */
        TEAMS_CACHE,
        /**
         * Stop the emotes cache
         */
        EMOTES_CACHE,
        /**
         * Stop the follower cache
         */
        FOLLOWERS_CACHE,
        /**
         * Stop the Streamlabs cache
         */
        DONATIONS_CACHE,
        /**
         * Stop the TipeeeStream cache
         */
        TIPEEESTREAM_CACHE,
        /**
         * Stop the StreamElements cache
         */
        STREAMELEMENTS_CACHE,
        /**
         * Stop the social media poller
         */
        SOCIAL_POLLER,
        /**
         * Release the social media platforms
         */
        SOCIAL_PLATFORMS,
        /**
         * Cancel the scripts' timers, so none runs while the scripts stop
         */
        SCRIPT_TIMERS,
        /**
         * Stop every script
         */
        SCRIPTS,
        /**
         * Send the Twitch API requests still queued, then stop the queue
         */
        HELIX_QUEUE,
        /**
         * Stop pinging the Song Requests player pages
         */
        YOUTUBE_PLAYER,
        /**
         * Close the web server
         */
        WEB_SERVER,
        /**
         * Give everything else a few seconds to stop
         */
        GRACE_PERIOD,
        /**
         * Close the database
         */
        DATASTORE,
        /**
         * Save {@code botlogin.txt}
         */
        BOTLOGIN,
        /**
         * Delete the PID file
         */
        PID_FILE,
        /**
         * Shut down the shared thread pool
         */
        EXECUTOR
    }

    private final Map<Step, List<Runnable>> actions = new EnumMap<>(Step.class);
    private Step running = null;
    private boolean started = false;

    /**
     * Creates a coordinator with no steps registered
     */
    StopCoordinator() {
    }

    /**
     * Registers an action to run at a step. Actions registered for the same step run in the order they were registered
     * <p>
     * An action registered after its step has run is ignored
     *
     * @param step the step
     * @param action the action
     */
    public void register(Step step, Runnable action) {
        synchronized (this.actions) {
            if (this.running != null && this.running.compareTo(step) >= 0) {
                tv.phantombot.console.debug.println("Stop step " + step + " has already run");
                return;
            }

            this.actions.computeIfAbsent(step, s -> new ArrayList<>()).add(action);
        }
    }

    /**
     * Registers an action that first writes what it stops to the console and the debug output
     *
     * @param step the step
     * @param message the line written to the console
     * @param debugMessage the line written to the debug output
     * @param action the action
     */
    public void register(Step step, String message, String debugMessage, Runnable action) {
        this.register(step, () -> {
            tv.phantombot.console.out.println(message);
            tv.phantombot.console.debug.println(debugMessage);
            action.run();
        });
    }

    /**
     * Runs every registered action once, step by step. An action that throws is reported, and the next one runs
     */
    public void stopAll() {
        synchronized (this.actions) {
            if (this.started) {
                return;
            }

            this.started = true;
        }

        for (Step step : Step.values()) {
            List<Runnable> stepActions;

            synchronized (this.actions) {
                this.running = step;
                stepActions = this.actions.remove(step);
            }

            if (stepActions != null) {
                for (Runnable action : stepActions) {
                    try {
                        action.run();
                    } catch (RuntimeException ex) {
                        tv.phantombot.console.err.printStackTrace(ex);
                    }
                }
            }
        }
    }
}
