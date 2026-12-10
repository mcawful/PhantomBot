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
package tv.phantombot.twitch.emotes;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.ScheduledFuture;
import java.util.stream.Collectors;

import org.apache.commons.lang3.Validate;

import tv.phantombot.twitch.cache.ViewerCache;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import tv.phantombot.event.EventBus;
import tv.phantombot.event.emotes.EmotesGetEvent;
import java.time.Duration;
import org.springframework.scheduling.TaskScheduler;
import tv.phantombot.app.StopCoordinator;

@Component
public class EmotesCache {

    private static final long INTERVAL_MINUTES = 60;

    private final List<EmoteProvider> emoteProviders;
    private Instant timeoutExpire = Instant.now();
    private Instant lastFail = Instant.now();
    private int numFail = 0;
    private ScheduledFuture<?> update;

    private final BttvApiV3 bttvApi;
    private final EventBus eventBus;
    private final FrankerFacezApiV1 frankerFacezApi;
    private final SevenTVAPIv3 sevenTvApi;
    private final ObjectProvider<ViewerCache> viewerCacheProvider;
    private final TaskScheduler taskScheduler;
    private final StopCoordinator stopCoordinator;

    private EmotesCache(BttvApiV3 bttvApi, EventBus eventBus, FrankerFacezApiV1 frankerFacezApi, SevenTVAPIv3 sevenTvApi,
            ObjectProvider<ViewerCache> viewerCacheProvider, TaskScheduler taskScheduler, StopCoordinator stopCoordinator) {
        this.bttvApi = bttvApi;
        this.eventBus = eventBus;
        this.frankerFacezApi = frankerFacezApi;
        this.sevenTvApi = sevenTvApi;
        this.viewerCacheProvider = viewerCacheProvider;
        this.taskScheduler = taskScheduler;
        this.stopCoordinator = stopCoordinator;

        this.emoteProviders = List.of(
                this.bttvApi,
                this.frankerFacezApi,
                this.sevenTvApi
        );

    }

    /**
     * Starts updating the emotes now and every hour, and registers the step that stops it. Called once, when the bot joins its
     * channel
     */
    public void start() {
        this.stopCoordinator.register(StopCoordinator.Step.EMOTES_CACHE, "Terminating the emotes cache...", "Kill EmotesCache", this::kill);
        this.update = this.taskScheduler.scheduleAtFixedRate(this::run, Duration.ofMinutes(INTERVAL_MINUTES));
    }

    private void checkLastFail() {
        this.numFail = (lastFail.isAfter(Instant.now()) ? this.numFail + 1 : 1);

        lastFail = Instant.now().plus(1, ChronoUnit.MINUTES);

        if (numFail > 5) {
            timeoutExpire = Instant.now().plus(1, ChronoUnit.MINUTES);
        }
    }

    private void run() {
        try {
            if (Instant.now().isAfter(timeoutExpire)) {
                this.updateCache();
            }
        } catch (Exception ex) {
            checkLastFail();
            tv.phantombot.console.err.printStackTrace(ex);
        }
    }

    private void updateCache() {
        // We know, the broadcaster identity is potentially needed by the emoteProviders, so we do a check here
        // once, so it's not necessary to implement more logic as needed in the providers
        if (this.viewerCacheProvider.getObject().broadcaster() == null) {
            tv.phantombot.console.warn.println("Broadcaster is not in Viewer Cache. Skipping emote cache update");
            return;
        }
        List<EmotesSet> providerEmotes = this.emoteProviders.stream()
                .map(this::getProviderEmotes)
                .collect(Collectors.toList());

        tv.phantombot.console.debug.println("Pushing EmotesGetEvent to EventBus");
        this.eventBus.postAsync(new EmotesGetEvent(providerEmotes));
    }

    protected EmotesSet getProviderEmotes(EmoteProvider provider){
        List<EmoteEntry> localEmotes = null;
        List<EmoteEntry> sharedEmotes = null;
        List<EmoteEntry> globalEmotes = null;

        tv.phantombot.console.debug.println("Getting local emotes of " + provider.getProviderName());
        try {
            localEmotes = provider.getLocalEmotes();
        } catch (EmoteApiRequestFailedException e) {
            tv.phantombot.console.err.println("Failed to get local emotes of " + provider.getProviderName() + ":" + e);
        }

        tv.phantombot.console.debug.println("Getting shared emotes of " + provider.getProviderName());
        try {
            sharedEmotes = provider.getSharedEmotes();
        } catch (EmoteApiRequestFailedException e) {
            tv.phantombot.console.err.println("Failed to get shared emotes of " + provider.getProviderName() + ":" + e);
        }

        tv.phantombot.console.debug.println("Getting global emotes of " + provider.getProviderName());
        try {
            globalEmotes = provider.getGlobalEmotes();
        } catch (EmoteApiRequestFailedException e) {
            tv.phantombot.console.err.println("Failed to get global emotes of " + provider.getProviderName() + ":" + e);
        }
        return new EmotesSet(provider.getProviderName(), localEmotes, sharedEmotes, globalEmotes);
    }

    /**
     * Stops the hourly update
     */
    public void kill() {
        if (this.update != null) {
            this.update.cancel(false);
        }
    }

    /**
     * Contains emotes for the different categories local, shared and global from an
     * emote provider. Collections can be null if not supplied or supported by the provider
     */
    public static class EmotesSet {
        public final String provider;
        private final List<EmoteEntry> localEmotes;
        private final List<EmoteEntry> sharedEmotes;
        private final List<EmoteEntry> globalEmotes;

        public EmotesSet(String provider, List<EmoteEntry> localEmotes, List<EmoteEntry> sharedEmotes, List<EmoteEntry> globalEmotes) {
            Validate.notEmpty(provider, "provider can't be null");
            this.provider = provider;
            this.localEmotes = localEmotes;
            this.sharedEmotes = sharedEmotes;
            this.globalEmotes = globalEmotes;
        }

        public String getProvider() {
            return this.provider;
        }

        public List<EmoteEntry> getLocalEmotes() {
            return this.localEmotes;
        }

        public List<EmoteEntry> getSharedEmotes() {
            return this.sharedEmotes;
        }

        public List<EmoteEntry> getGlobalEmotes() {
            return this.globalEmotes;
        }

        public String toString() {
            return "EmotesCache.EmotesSet(provider=" + this.getProvider() + ", localEmotes=" + this.getLocalEmotes() + ", sharedEmotes=" + this.getSharedEmotes() + ", globalEmotes=" + this.getGlobalEmotes() + ")";
        }
    }
}
