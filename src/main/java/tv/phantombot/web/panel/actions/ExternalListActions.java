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
package tv.phantombot.web.panel.actions;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import org.json.JSONObject;
import org.json.JSONStringer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import reactor.core.publisher.Mono;
import tv.phantombot.discord.DiscordAPI;
import tv.phantombot.twitch.cache.ViewerCache;
import tv.phantombot.twitch.helix.Helix;
import tv.phantombot.web.panel.PanelAccess;
import tv.phantombot.web.panel.PanelBroadcaster;
import tv.phantombot.web.panel.TestData;

/**
 * Answers the panel's requests for lists kept by Discord and Twitch: the Discord channels, the channel points rewards and the
 * Power-ups, and the two test lists
 *
 * @author mcawful
 */
@Component
public class ExternalListActions {

    private final ObjectProvider<DiscordAPI> discordProvider;
    private final ObjectProvider<Helix> helixProvider;
    private final PanelAccess access;
    private final PanelBroadcaster broadcaster;
    private final ObjectProvider<ViewerCache> viewerCacheProvider;

    /**
     * Constructor
     *
     * @param discordProvider the Discord connection
     * @param helixProvider the Twitch API
     * @param access the permission checks
     * @param broadcaster sends the permission notification
     * @param viewerCacheProvider gives the broadcaster's user id for the test lists
     */
    public ExternalListActions(ObjectProvider<DiscordAPI> discordProvider, ObjectProvider<Helix> helixProvider, PanelAccess access,
            PanelBroadcaster broadcaster, ObjectProvider<ViewerCache> viewerCacheProvider) {
        this.discordProvider = discordProvider;
        this.helixProvider = helixProvider;
        this.access = access;
        this.broadcaster = broadcaster;
        this.viewerCacheProvider = viewerCacheProvider;
    }

    /**
     * Checks that the request's user may read a section, and sends the permission notification if not
     *
     * @param request the request
     * @param section the section
     * @return {@code true} if allowed
     */
    private boolean allowed(PanelRequest request, String section) {
        if (!this.access.section(request.user(), section, false)) {
            this.broadcaster.denied(request.session());
            return false;
        }
        return true;
    }

    /**
     * Sends the Discord server's channels by category ({@code discordchannellist}) once Discord has answered
     *
     * @param request the request
     */
    public void discordChannels(PanelRequest request) {
        if (!this.allowed(request, "discord")) {
            return;
        }
        HashMap<String, Map<String, String>> data = new HashMap<>();
        this.discordProvider.getObject().getAllChannelInfoAsync(data).doOnComplete(() -> {
            JSONStringer jsonObject = new JSONStringer();
            jsonObject.object().key("query_id").value(request.id("discordchannellist"));
            jsonObject.key("results").object().key("data").object();

            data.forEach((category, channels) -> {
                jsonObject.key(category).object();
                channels.forEach((channel, info) -> {
                    if (channel.equals("name")) {
                        jsonObject.key(channel).value(info);
                    } else {
                        try {
                            jsonObject.key(channel).object();
                            String[] sinfo = info.split(":", 2);
                            jsonObject.key("type").value(sinfo[0]);
                            jsonObject.key("name").value(sinfo[1]);
                        } catch (IndexOutOfBoundsException ex) {
                            tv.phantombot.console.err.printStackTrace(ex);
                        } finally {
                            jsonObject.endObject();
                        }
                    }
                });
                jsonObject.endObject();
            });

            jsonObject.endObject().endObject().endObject();
            request.send(jsonObject.toString());
        }).subscribe();
    }

    /**
     * Sends the channel points rewards ({@code channelpointslist}) once Twitch has answered
     *
     * @param request the request
     */
    public void channelPoints(PanelRequest request) {
        this.twitchList(request, "channelpointslist", () -> this.helixProvider.getObject().getCustomRewardAsync(null, null));
    }

    /**
     * Sends the Power-ups ({@code powerupslist}) once Twitch has answered
     *
     * @param request the request
     */
    public void powerUps(PanelRequest request) {
        this.twitchList(request, "powerupslist", () -> this.helixProvider.getObject().getCustomPowerUpAsync(null));
    }

    /**
     * Sends a list from the Twitch API, or the error Twitch gave
     *
     * @param request the request
     * @param idKey the field holding the request's id
     * @param list asks Twitch for the list
     */
    private void twitchList(PanelRequest request, String idKey, Supplier<Mono<JSONObject>> list) {
        if (!this.allowed(request, "loyalty")) {
            return;
        }
        list.get().doOnSuccess(json -> {
            JSONStringer jsonObject = new JSONStringer();
            jsonObject.object().key("query_id").value(request.id(idKey));
            jsonObject.key("results").object();
            if (json.has("data")) {
                jsonObject.key("data").array();
                json.getJSONArray("data").forEach(jsonObject::value);
                jsonObject.endArray();
            } else {
                jsonObject.key("error").value(json.has("error") ? json.getString("error") : "UNKWN");
                jsonObject.key("message").value(json.has("message") ? json.getString("message") : "UNKNOWN");
                jsonObject.key("status").value(json.has("status") ? json.getInt("status") : -1);
            }
            jsonObject.endObject().endObject();
            request.send(jsonObject.toString());
        }).doOnError(tv.phantombot.console.err::printStackTrace).subscribe();
    }

    /**
     * Sends the test list of channel points rewards ({@code channelpointslisttest})
     *
     * @param request the request
     */
    public void channelPointsTest(PanelRequest request) {
        this.testList(request, "channelpointslisttest", () -> TestData.Redeemables(this.broadcasterId()));
    }

    /**
     * Sends the test list of Power-ups ({@code powerupslisttest})
     *
     * @param request the request
     */
    public void powerUpsTest(PanelRequest request) {
        this.testList(request, "powerupslisttest", () -> TestData.PowerUps(this.broadcasterId()));
    }

    private String broadcasterId() {
        return this.viewerCacheProvider.getObject().broadcaster().id();
    }

    private void testList(PanelRequest request, String idKey, Supplier<List<JSONObject>> data) {
        if (!this.allowed(request, "loyalty")) {
            return;
        }
        JSONStringer jsonObject = new JSONStringer();
        jsonObject.object().key("query_id").value(request.id(idKey));
        jsonObject.key("results").object();
        jsonObject.key("data").array();
        data.get().forEach(jsonObject::value);
        jsonObject.endArray();
        jsonObject.endObject().endObject();
        request.send(jsonObject.toString());
    }
}
