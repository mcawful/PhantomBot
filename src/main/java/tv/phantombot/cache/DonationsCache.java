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
package tv.phantombot.cache;

import java.net.URISyntaxException;
import java.util.Collections;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import org.json.JSONArray;
import org.json.JSONObject;

import com.gmt2001.util.concurrent.ExecutorService;
import com.illusionaryone.StreamLabsAPI;

import net.engio.mbassy.listener.Handler;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import tv.phantombot.PhantomBot;
import tv.phantombot.PhantomBotApplication;
import tv.phantombot.StopCoordinator;
import tv.phantombot.event.EventBus;
import tv.phantombot.event.Listener;
import tv.phantombot.event.streamlabs.donate.StreamLabsDonationEvent;
import tv.phantombot.event.streamlabs.donate.StreamLabsDonationInitializedEvent;
import tv.phantombot.event.webpanel.websocket.WebPanelSocketUpdateEvent;
import tv.phantombot.httpserver.WebEndpoints;

@Component
public class DonationsCache implements Listener {

    /**
     * Provides the instance of {@link DonationsCache}
     *
     * @return the instance
     * @deprecated Inject {@link DonationsCache} with Spring instead; this method is kept for scripts and for code outside the application context
     */
    @Deprecated
    public static DonationsCache instance() {
        return PhantomBotApplication.getBean(DonationsCache.class);
    }

    private ScheduledFuture<?> updateFuture = null;
    private boolean firstUpdate = true;
    private int lastId;
    private long lastTimestamp = 0;

    private final EventBus eventBus;
    private final ObjectProvider<PhantomBot> phantomBotProvider;
    private final ObjectProvider<StreamLabsAPI> streamLabsApiProvider;
    private final ObjectProvider<WebEndpoints> webEndpointsProvider;

    private DonationsCache(EventBus eventBus, ObjectProvider<PhantomBot> phantomBotProvider, StopCoordinator stopCoordinator,
            ObjectProvider<StreamLabsAPI> streamLabsApiProvider, ObjectProvider<WebEndpoints> webEndpointsProvider) {
        this.eventBus = eventBus;
        this.phantomBotProvider = phantomBotProvider;
        this.streamLabsApiProvider = streamLabsApiProvider;
        this.webEndpointsProvider = webEndpointsProvider;
        this.lastId = this.phantomBotProvider.getObject().getDataStore().GetInteger("settings", "", "DonationsCache_lastId");

        this.updateFuture = ExecutorService.scheduleAtFixedRate(this::run, 20, 30, TimeUnit.SECONDS);
        stopCoordinator.register(StopCoordinator.Step.DONATIONS_CACHE, () -> {
            com.gmt2001.Console.out.println("Terminating the Streamlabs cache...");
            com.gmt2001.Console.debug.println("Kill DonationsCache");
            this.kill();
        });
    }

    private void run() {
        try {
            if (StreamLabsAPI.hasAccessToken()) {
                this.updateCache();
            }
        } catch (Exception ex) {
            com.gmt2001.Console.err.printStackTrace(ex);
        }
    }

    private void updateCache() throws Exception {
        JSONObject jsonResult = this.streamLabsApiProvider.getObject().GetDonations(this.lastId);
        JSONArray donations = null;
        boolean hasChanged = false;

        com.gmt2001.Console.debug.println("DonationsCache::updateCache");

        if (jsonResult.getBoolean("_success")) {
            if (jsonResult.getInt("_http") == 200) {
                donations = jsonResult.getJSONArray("data");
            } else if (jsonResult.optString("message", "").contains("Unauthorized")) {
                com.gmt2001.Console.err.println("DonationsCache.updateCache: Bad API key for StreamLabs.");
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

                if (!this.phantomBotProvider.getObject().getDataStore().exists("donations", String.valueOf(donationId))) {
                    this.eventBus.postAsync(new StreamLabsDonationEvent(donations.getJSONObject(i)));
                }
            }
        }

        if (this.firstUpdate) {
            this.firstUpdate = false;
            this.eventBus.postAsync(new StreamLabsDonationInitializedEvent());
        }

        if (hasChanged) {
            this.phantomBotProvider.getObject().getDataStore().SetInteger("settings", "", "DonationsCache_lastId", this.lastId);
        }
    }

    @Handler
    public void onWebPanelSocketUpdateEvent(WebPanelSocketUpdateEvent event) {
        if (event.getId().equals("streamlabs_authorize") && event.getArgs().length >= 4) {
            try {
                this.webEndpointsProvider.getObject().panelSocketOrNull().sendObject(event.getId(), Collections.singletonMap("success",
                StreamLabsAPI.authorize(event.getArgs()[0], event.getArgs()[1], event.getArgs()[2], event.getArgs()[3])));
            } catch (URISyntaxException ex) {
                this.webEndpointsProvider.getObject().panelSocketOrNull().sendObject(event.getId(), Collections.singletonMap("success", false));
                com.gmt2001.Console.err.printStackTrace(ex);
            }
        }
    }

    public void kill() {
        if (this.updateFuture != null) {
            this.updateFuture.cancel(true);
        }
    }
}
