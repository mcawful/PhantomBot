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
package tv.phantombot.twitch;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import net.engio.mbassy.listener.Handler;
import tv.phantombot.app.StopCoordinator;
import tv.phantombot.app.StopCoordinator.Step;
import tv.phantombot.event.Listener;
import tv.phantombot.event.irc.complete.IrcJoinCompleteEvent;
import tv.phantombot.integrations.social.SocialPoller;
import tv.phantombot.integrations.streamelements.StreamElementsCache;
import tv.phantombot.integrations.streamlabs.DonationsCache;
import tv.phantombot.integrations.tipeeestream.TipeeeStreamCache;
import tv.phantombot.script.ScriptGlobals;
import tv.phantombot.script.ScriptGlobals.Phase;
import tv.phantombot.twitch.auth.TwitchValidate;
import tv.phantombot.twitch.cache.FollowersCache;
import tv.phantombot.twitch.cache.TwitchTeamsCache;
import tv.phantombot.twitch.emotes.EmotesCache;
import tv.phantombot.twitch.eventsub.EventSub;

/**
 * Starts the caches and EventSub once the bot has joined its channel, and registers the steps that stop the caches
 *
 * @author mcawful
 */
@Component
public final class ChannelJoinService implements Listener {

    private final BotIdentity botIdentity;
    private final ObjectProvider<DonationsCache> donationsCacheProvider;
    private final ObjectProvider<EmotesCache> emotesCacheProvider;
    private final ObjectProvider<EventSub> eventSubProvider;
    private final ObjectProvider<FollowersCache> followersCacheProvider;
    private final ScriptGlobals scriptGlobals;
    private final ObjectProvider<SocialPoller> socialPollerProvider;
    private final StopCoordinator stopCoordinator;
    private final ObjectProvider<StreamElementsCache> streamElementsCacheProvider;
    private final ObjectProvider<TipeeeStreamCache> tipeeeStreamCacheProvider;
    private final ObjectProvider<TwitchTeamsCache> twitchTeamsCacheProvider;
    private final ObjectProvider<TwitchValidate> twitchValidateProvider;
    private boolean joined = false;

    /**
     * Constructor
     *
     * @param botIdentity the {@link BotIdentity}
     * @param donationsCacheProvider provides the {@link DonationsCache}
     * @param emotesCacheProvider provides the {@link EmotesCache}
     * @param eventSubProvider provides the {@link EventSub}
     * @param followersCacheProvider provides the {@link FollowersCache}
     * @param scriptGlobals the {@link ScriptGlobals}
     * @param socialPollerProvider provides the {@link SocialPoller}
     * @param stopCoordinator the {@link StopCoordinator}
     * @param streamElementsCacheProvider provides the {@link StreamElementsCache}
     * @param tipeeeStreamCacheProvider provides the {@link TipeeeStreamCache}
     * @param twitchTeamsCacheProvider provides the {@link TwitchTeamsCache}
     * @param twitchValidateProvider provides the {@link TwitchValidate}
     */
    ChannelJoinService(BotIdentity botIdentity, ObjectProvider<DonationsCache> donationsCacheProvider,
            ObjectProvider<EmotesCache> emotesCacheProvider, ObjectProvider<EventSub> eventSubProvider,
            ObjectProvider<FollowersCache> followersCacheProvider, ScriptGlobals scriptGlobals, ObjectProvider<SocialPoller> socialPollerProvider,
            StopCoordinator stopCoordinator, ObjectProvider<StreamElementsCache> streamElementsCacheProvider,
            ObjectProvider<TipeeeStreamCache> tipeeeStreamCacheProvider, ObjectProvider<TwitchTeamsCache> twitchTeamsCacheProvider,
            ObjectProvider<TwitchValidate> twitchValidateProvider) {
        this.botIdentity = botIdentity;
        this.donationsCacheProvider = donationsCacheProvider;
        this.emotesCacheProvider = emotesCacheProvider;
        this.eventSubProvider = eventSubProvider;
        this.followersCacheProvider = followersCacheProvider;
        this.scriptGlobals = scriptGlobals;
        this.socialPollerProvider = socialPollerProvider;
        this.stopCoordinator = stopCoordinator;
        this.streamElementsCacheProvider = streamElementsCacheProvider;
        this.tipeeeStreamCacheProvider = tipeeeStreamCacheProvider;
        this.twitchTeamsCacheProvider = twitchTeamsCacheProvider;
        this.twitchValidateProvider = twitchValidateProvider;
    }

    /**
     * Connected to Twitch.
     * <p>
     * Starts the caches and EventSub the first time the bot joins its channel
     *
     * @param event the event
     */
    @Handler
    public void ircJoinComplete(IrcJoinCompleteEvent event) {
        synchronized (this) {
            if (this.joined) {
                tv.phantombot.console.debug.println("ircJoinComplete::joined::" + this.botIdentity.getChannelName());
                return;
            }

            this.joined = true;
        }

        tv.phantombot.console.debug.println("ircJoinComplete::" + this.botIdentity.getChannelName());

        tv.phantombot.console.debug.println("TwitchValidate.hasAPIScope(channel:moderate)=" + (this.twitchValidateProvider.getObject().hasAPIScope("channel:moderate") ? "t" : "f"));
        tv.phantombot.console.debug.println("TwitchValidate.hasAPIScope(channel:read:redemption)=" + (this.twitchValidateProvider.getObject().hasAPIScope("channel:read:redemptions") ? "t" : "f"));

        /* Load the caches for each channels */
        tv.phantombot.console.debug.println("Init Caches");
        TwitchTeamsCache twitchTeamCache = this.twitchTeamsCacheProvider.getObject();
        this.stopOnExit(Step.TEAMS_CACHE, "Terminating the Twitch Team cache...", "Kill TwitchTeamsCache", twitchTeamCache::kill);
        EmotesCache emotesCache = this.emotesCacheProvider.getObject();
        this.stopOnExit(Step.EMOTES_CACHE, "Terminating the emotes cache...", "Kill EmotesCache", emotesCache::kill);
        FollowersCache followersCache = this.followersCacheProvider.getObject();
        this.stopOnExit(Step.FOLLOWERS_CACHE, "Terminating the Twitch channel follower cache...", "Kill FollowersCache", followersCache::kill);

        this.donationsCacheProvider.getObject();
        TipeeeStreamCache tipeeeStreamCache = this.tipeeeStreamCacheProvider.getObject();
        this.stopOnExit(Step.TIPEEESTREAM_CACHE, "Terminating the TipeeeStream cache...", "Kill TipeeeStreamCache", tipeeeStreamCache::kill);
        StreamElementsCache streamElementCache = this.streamElementsCacheProvider.getObject();
        this.stopOnExit(Step.STREAMELEMENTS_CACHE, "Terminating the StreamElements cache...", "Kill StreamElementsCache", streamElementCache::kill);
        SocialPoller socialPoller = this.socialPollerProvider.getObject();
        this.stopOnExit(Step.SOCIAL_POLLER, "Terminating the social media poller...", "Kill SocialPoller", socialPoller::kill);

        tv.phantombot.console.debug.println("Init EventSub");
        this.eventSubProvider.getObject().start();

        /* Export these to the $. api for the sripts to use */
        this.scriptGlobals.expose(Phase.JOIN);
    }

    /**
     * Registers a step that stops a cache
     *
     * @param step the step
     * @param message the line written to the console
     * @param debugMessage the line written to the debug output
     * @param kill stops the cache
     */
    private void stopOnExit(Step step, String message, String debugMessage, Runnable kill) {
        this.stopCoordinator.register(step, () -> {
            tv.phantombot.console.out.println(message);
            tv.phantombot.console.debug.println(debugMessage);
            kill.run();
        });
    }
}
