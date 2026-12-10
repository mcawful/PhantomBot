/* astyle --style=java --indent=spaces=4 --mode=java */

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
package tv.phantombot.integrations.streamlabs;

import java.net.URISyntaxException;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.concurrent.ScheduledFuture;

import org.json.JSONArray;
import org.json.JSONObject;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Component;

import tv.phantombot.app.StopCoordinator;
import tv.phantombot.datastore.DataStore;
import tv.phantombot.event.EventBus;
import tv.phantombot.event.streamlabs.donate.StreamLabsDonationEvent;
import tv.phantombot.event.streamlabs.donate.StreamLabsDonationInitializedEvent;
import tv.phantombot.event.webpanel.websocket.WebPanelSocketUpdateEvent;
import tv.phantombot.web.panel.PanelBroadcaster;
import tv.phantombot.web.panel.PanelScriptEndpoint;

@Component
public class DonationsCache implements PanelScriptEndpoint {

    private volatile ScheduledFuture<?> updateFuture = null;
    private boolean firstUpdate = true;
    private int lastId;
    private long lastTimestamp = 0;

    private final EventBus eventBus;
    private final DataStore dataStore;
    private final StreamLabsAPI streamLabsApi;
    private final PanelBroadcaster panelBroadcaster;
    private final TaskScheduler taskScheduler;
    private final StopCoordinator stopCoordinator;

    private DonationsCache(EventBus eventBus, DataStore dataStore, StopCoordinator stopCoordinator,
            StreamLabsAPI streamLabsApi, PanelBroadcaster panelBroadcaster, TaskScheduler taskScheduler) {
        this.eventBus = eventBus;
        this.dataStore = dataStore;
        this.streamLabsApi = streamLabsApi;
        this.panelBroadcaster = panelBroadcaster;
        this.taskScheduler = taskScheduler;
        this.stopCoordinator = stopCoordinator;
    }

    /**
     * Reads the last donation seen, starts checking for new ones every 30 seconds, after 20 seconds, and registers the step that
     * stops it. Called once, when the bot joins its channel
     */
    public void start() {
        this.lastId = this.dataStore.GetInteger("settings", "", "DonationsCache_lastId");
        this.updateFuture = this.taskScheduler.scheduleAtFixedRate(this::run, Instant.now().plusSeconds(20), Duration.ofSeconds(30));
        this.stopCoordinator.register(StopCoordinator.Step.DONATIONS_CACHE, "Terminating the Streamlabs cache...",
                "Kill DonationsCache", this::kill);
    }

    private void run() {
        try {
            if (this.streamLabsApi.hasAccessToken()) {
                this.updateCache();
            }
        } catch (Exception ex) {
            tv.phantombot.console.err.printStackTrace(ex);
        }
    }

    private void updateCache() throws Exception {
        JSONObject jsonResult = this.streamLabsApi.GetDonations(this.lastId);
        JSONArray donations = null;
        boolean hasChanged = false;

        tv.phantombot.console.debug.println("DonationsCache::updateCache");

        if (jsonResult.getBoolean("_success")) {
            if (jsonResult.getInt("_http") == 200) {
                donations = jsonResult.getJSONArray("data");
            } else if (jsonResult.optString("message", "").contains("Unauthorized")) {
                tv.phantombot.console.err.println("DonationsCache.updateCache: Bad API key for StreamLabs.");
                return;
            }
        }

        if (donations != null) {
            for (int i = 0; i < donations.length(); i++) {
                int donationId = Integer.parseInt(donations.getJSONObject(i).get("donation_id").toString());
                long donationTimestamp = Long.parseLong(donations.getJSONObject(i).get("created_at").toString());

                if (donationTimestamp > this.lastTimestamp //most recent
                    || (donationTimestamp == this.lastTimestamp && donationId > this.lastId)) { //unix epoch in seconds, could have multiple donations with same timestamp, use highest ID
                    this.lastId = donationId;
                    this.lastTimestamp = donationTimestamp;
                    hasChanged = true;
                }

                if (!this.dataStore.exists("donations", String.valueOf(donationId))) {
                    this.eventBus.postAsync(new StreamLabsDonationEvent(donations.getJSONObject(i)));
                }
            }
        }

        if (this.firstUpdate) {
            this.firstUpdate = false;
            this.eventBus.postAsync(new StreamLabsDonationInitializedEvent());
        }

        if (hasChanged) {
            this.dataStore.SetInteger("settings", "", "DonationsCache_lastId", this.lastId);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String script() {
        return "DonationsCache.java";
    }

    /**
     * Answers the panel's request to authorize Streamlabs
     *
     * @param event the request
     */
    @Override
    public void handle(WebPanelSocketUpdateEvent event) {
        if (event.getId().equals("streamlabs_authorize") && event.getArgs().length >= 4) {
            try {
                this.panelBroadcaster.object(event.getId(), Collections.singletonMap("success",
                this.streamLabsApi.authorize(event.getArgs()[0], event.getArgs()[1], event.getArgs()[2], event.getArgs()[3])));
            } catch (URISyntaxException ex) {
                this.panelBroadcaster.object(event.getId(), Collections.singletonMap("success", false));
                tv.phantombot.console.err.printStackTrace(ex);
            }
        }
    }

    public void kill() {
        if (this.updateFuture != null) {
            this.updateFuture.cancel(true);
        }
    }
}
