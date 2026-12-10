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

import org.springframework.stereotype.Component;

import net.engio.mbassy.listener.Handler;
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
 * Starts the caches and EventSub once the bot has joined its channel; each registers the step that stops it
 *
 * @author mcawful
 */
@Component
public final class ChannelJoinService implements Listener {

    private final BotIdentity botIdentity;
    private final DonationsCache donationsCache;
    private final EmotesCache emotesCache;
    private final EventSub eventSub;
    private final FollowersCache followersCache;
    private final ScriptGlobals scriptGlobals;
    private final SocialPoller socialPoller;
    private final StreamElementsCache streamElementsCache;
    private final TipeeeStreamCache tipeeeStreamCache;
    private final TwitchTeamsCache twitchTeamsCache;
    private final TwitchValidate twitchValidate;
    private boolean joined = false;

    /**
     * Constructor
     *
     * @param botIdentity the {@link BotIdentity}
     * @param donationsCache the {@link DonationsCache}
     * @param emotesCache the {@link EmotesCache}
     * @param eventSub the {@link EventSub}
     * @param followersCache the {@link FollowersCache}
     * @param scriptGlobals the {@link ScriptGlobals}
     * @param socialPoller the {@link SocialPoller}
     * @param streamElementsCache the {@link StreamElementsCache}
     * @param tipeeeStreamCache the {@link TipeeeStreamCache}
     * @param twitchTeamsCache the {@link TwitchTeamsCache}
     * @param twitchValidate the {@link TwitchValidate}
     */
    ChannelJoinService(BotIdentity botIdentity, DonationsCache donationsCache,
            EmotesCache emotesCache, EventSub eventSub,
            FollowersCache followersCache, ScriptGlobals scriptGlobals, SocialPoller socialPoller,
            StreamElementsCache streamElementsCache,
            TipeeeStreamCache tipeeeStreamCache, TwitchTeamsCache twitchTeamsCache,
            TwitchValidate twitchValidate) {
        this.botIdentity = botIdentity;
        this.donationsCache = donationsCache;
        this.emotesCache = emotesCache;
        this.eventSub = eventSub;
        this.followersCache = followersCache;
        this.scriptGlobals = scriptGlobals;
        this.socialPoller = socialPoller;
        this.streamElementsCache = streamElementsCache;
        this.tipeeeStreamCache = tipeeeStreamCache;
        this.twitchTeamsCache = twitchTeamsCache;
        this.twitchValidate = twitchValidate;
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

        tv.phantombot.console.debug.println("TwitchValidate.hasAPIScope(channel:moderate)=" + (this.twitchValidate.hasAPIScope("channel:moderate") ? "t" : "f"));
        tv.phantombot.console.debug.println("TwitchValidate.hasAPIScope(channel:read:redemption)=" + (this.twitchValidate.hasAPIScope("channel:read:redemptions") ? "t" : "f"));

        /* Load the caches for each channels */
        tv.phantombot.console.debug.println("Init Caches");
        this.twitchTeamsCache.start();
        this.emotesCache.start();
        this.followersCache.start();
        this.donationsCache.start();
        this.tipeeeStreamCache.start();
        this.streamElementsCache.start();
        this.socialPoller.start();

        tv.phantombot.console.debug.println("Init EventSub");
        this.eventSub.start();

        /* Export these to the $. api for the sripts to use */
        this.scriptGlobals.expose(Phase.JOIN);
    }
}
