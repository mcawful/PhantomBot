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
package tv.phantombot.integrations.streamelements;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;

import org.json.JSONArray;
import org.json.JSONObject;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Component;

import tv.phantombot.app.StopCoordinator;
import tv.phantombot.datastore.DataStore;
import tv.phantombot.event.EventBus;
import tv.phantombot.event.streamelements.donate.StreamElementsDonationEvent;
import tv.phantombot.event.streamelements.donate.StreamElementsDonationInitializedEvent;

@Component
public class StreamElementsCache {

    private Map<String, JSONObject> cache = new ConcurrentHashMap<>();
    private volatile ScheduledFuture<?> updateFuture = null;
    private boolean firstUpdate = true;

    private final EventBus eventBus;
    private final DataStore dataStore;
    private final StreamElementsAPIv2 streamElementsApi;
    private final TaskScheduler taskScheduler;
    private final StopCoordinator stopCoordinator;

    private StreamElementsCache(EventBus eventBus, DataStore dataStore, StreamElementsAPIv2 streamElementsApi, TaskScheduler taskScheduler,
            StopCoordinator stopCoordinator) {
        this.eventBus = eventBus;
        this.dataStore = dataStore;
        this.streamElementsApi = streamElementsApi;
        this.taskScheduler = taskScheduler;
        this.stopCoordinator = stopCoordinator;
    }

    /**
     * Starts checking for new donations every 30 seconds, after 20 seconds, and registers the step that stops it. Called once,
     * when the bot joins its channel
     */
    public void start() {
        this.updateFuture = this.taskScheduler.scheduleAtFixedRate(this::run, Instant.now().plusSeconds(20), Duration.ofSeconds(30));
        this.stopCoordinator.register(StopCoordinator.Step.STREAMELEMENTS_CACHE, "Terminating the StreamElements cache...",
                "Kill StreamElementsCache", this::kill);
    }

    /**
     * Checks if the donation has been cached.
     *
     * @param donationID
     * @return
     */
    public boolean exists(String donationID) {
        return cache.containsKey(donationID);
    }

    /**
     * Returns the current cache count (size/length),
     *
     * @return
     */
    public int count() {
        return cache.size();
    }

    private void run() {
        try {
            if (this.streamElementsApi.hasJWT()) {
                this.updateCache();
            }
        } catch (Exception ex) {
            tv.phantombot.console.err.printStackTrace(ex);
        }

    }

    /**
     * Updates the cache by calling the TipeeeStream API.
     */
    private void updateCache() throws Exception {
        Map<String, JSONObject> newCache = new ConcurrentHashMap<>();
        JSONObject jsonResult;
        JSONObject object;
        JSONArray donations = null;

        tv.phantombot.console.debug.println("StreamElementsCache::updateCache");

        jsonResult = this.streamElementsApi.GetDonations();

        if (jsonResult.getBoolean("_success")) {
            if (jsonResult.getInt("_http") == 200) {
                if (jsonResult.has("docs")) {
                    donations = jsonResult.getJSONArray("docs");
                    for (int i = 0; i < donations.length(); i++) {
                        object = donations.getJSONObject(i);
                        newCache.put(object.getString("_id"), object);
                    }
                }
            } else {
                if (jsonResult.has("error") && jsonResult.getString("error").equalsIgnoreCase("Unauthorized")) {
                    tv.phantombot.console.err.println("StreamElementsCache.updateCache: Bad JWT token.");
                }
            }
        }

        if (firstUpdate) {
            firstUpdate = false;
            this.eventBus.postAsync(new StreamElementsDonationInitializedEvent());
        }

        if (donations != null) {
            for (int i = 0; i < donations.length(); i++) {
                if ((cache == null || !cache.containsKey(donations.getJSONObject(i).getString("_id")))
                        && !this.dataStore.exists("donations", donations.getJSONObject(i).getString("_id"))) {
                    this.eventBus.postAsync(new StreamElementsDonationEvent(donations.getJSONObject(i).toString()));
                }
            }
        }

        this.cache = newCache;
    }

    /**
     * Sets the current cache.
     *
     * @param cache
     */
    public void setCache(Map<String, JSONObject> cache) {
        this.cache = cache;
    }

    /**
     * Returns the current cache.
     *
     * @return Current cache.
     */
    public Map<String, JSONObject> getCache() {
        return cache;
    }

    /**
     * Kills the current cache.
     */
    public void kill() {
        if (this.updateFuture != null) {
            this.updateFuture.cancel(true);
        }
    }
}
