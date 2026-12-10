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
package tv.phantombot.integrations.tipeeestream;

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
import tv.phantombot.event.tipeeestream.donate.TipeeeStreamDonationEvent;
import tv.phantombot.event.tipeeestream.donate.TipeeeStreamDonationInitializedEvent;

@Component
public class TipeeeStreamCache {

    private Map<String, String> cache = new ConcurrentHashMap<>();
    private volatile ScheduledFuture<?> updateFuture = null;
    private boolean firstUpdate = true;

    private final EventBus eventBus;
    private final DataStore dataStore;
    private final TipeeeStreamAPIv1 tipeeeStreamApi;
    private final TaskScheduler taskScheduler;
    private final StopCoordinator stopCoordinator;

    private TipeeeStreamCache(EventBus eventBus, DataStore dataStore, TipeeeStreamAPIv1 tipeeeStreamApi, TaskScheduler taskScheduler,
            StopCoordinator stopCoordinator) {
        this.eventBus = eventBus;
        this.dataStore = dataStore;
        this.tipeeeStreamApi = tipeeeStreamApi;
        this.taskScheduler = taskScheduler;
        this.stopCoordinator = stopCoordinator;
    }

    /**
     * Starts checking for new donations every 30 seconds, after 20 seconds, and registers the step that stops it. Called once,
     * when the bot joins its channel
     */
    public void start() {
        this.updateFuture = this.taskScheduler.scheduleAtFixedRate(this::run, Instant.now().plusSeconds(20), Duration.ofSeconds(30));
        this.stopCoordinator.register(StopCoordinator.Step.TIPEEESTREAM_CACHE, "Terminating the TipeeeStream cache...",
                "Kill TipeeeStreamCache", this::kill);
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
            if (this.tipeeeStreamApi.hasOauth()) {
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
        Map<String, String> newCache = new ConcurrentHashMap<>();
        JSONObject jsonResult;
        JSONObject object;
        JSONArray donations = null;

        tv.phantombot.console.debug.println("TipeeeStreamCache::updateCache");

        jsonResult = this.tipeeeStreamApi.GetDonations();

        if (jsonResult.getBoolean("_success")) {
            if (jsonResult.getInt("_http") == 200) {
                if (jsonResult.has("datas")) {
                    object = jsonResult.getJSONObject("datas");
                    if (object.has("items")) {
                        donations = object.getJSONArray("items");
                        for (int i = 0; i < donations.length(); i++) {
                            newCache.put(donations.getJSONObject(i).get("id").toString(), donations.getJSONObject(i).get("id").toString());
                        }
                    }
                }
            } else {
                if (jsonResult.optString("message", "").contains("authentification")) {
                    tv.phantombot.console.err.println("TipeeeStreamCache.updateCache: Bad API key disabling the TipeeeStream module.");
                    this.dataStore.SetString("modules", "", "./handlers/tipeeestreamHandler.js", "false");
                    this.kill();
                }
            }
        }

        if (firstUpdate) {
            firstUpdate = false;
            this.eventBus.postAsync(new TipeeeStreamDonationInitializedEvent());
        }

        if (donations != null) {
            for (int i = 0; i < donations.length(); i++) {
                if ((cache == null || !cache.containsKey(donations.getJSONObject(i).get("id").toString()))
                        && !this.dataStore.exists("donations", donations.getJSONObject(i).get("id").toString())) {
                    this.eventBus.postAsync(new TipeeeStreamDonationEvent(donations.getJSONObject(i).toString()));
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
    public void setCache(Map<String, String> cache) {
        this.cache = cache;
    }

    /**
     * Returns the current cache.
     *
     * @return Current cache.
     */
    public Map<String, String> getCache() {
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
